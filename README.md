# AI-Powered PIM & WooCommerce Sync Service

A Product Information Management (PIM) REST API built with **Java 21 & Spring Boot**. It stores master product data, cleans up messy products with an **AI enrichment agent** (a bounded generate → validate → self-correct loop), and syncs them idempotently to the **WooCommerce REST API v3**.

> **Important:** by default the app runs in **mock mode**. The AI and the WooCommerce store are both simulated, so it works offline with no API keys. Nothing reaches a real model or a real store until you switch the modes in [Configuration](#configuration).

**Project links**
- Implementation plan and planning video:
https://drive.google.com/file/d/12yAIx14RGwcuq1V8XcYwtYw2HgxRzNWm/view?usp=sharing
- Process / demo video: https://drive.google.com/file/d/1Cm2opjUiGC8TL2iWpVmjLoe2N7x3n8qP/view?usp=sharing
- AI usage log: https://github.com/adityapednekar1701-cloud/pim-woocommerce-sync/blob/main/AI.md

---

## Scope

### In scope (v1)
1. **Product CRUD and change detection:** manage products (SKU, name, description, price, attributes, tags). A SHA-256 content hash skips syncs when nothing changed.
2. **AI enrichment agent:** cleans the name and attributes, writes a description and tags, validates the output against explicit rules, and retries with error feedback up to 3 times. If it still fails, the original data is kept.
3. **WooCommerce REST v3 sync (one-way):** look up by SKU, then `POST` to create or `PUT` to update. Retries `429`, `5xx` and network errors with exponential backoff.
4. **Sync status tracking:** each product stores its status, its WooCommerce ID, and the last error.

### Out of scope (deliberate trade-offs)
- **Custom frontend UI:** skipped to spend time on engineering and tests. Swagger UI covers interactive use.
- **Variable products, categories, tags as WooCommerce terms, and images:** simple products only. WooCommerce needs numeric IDs for tags and categories, so term mapping is left for a later version.
- **Two-way sync / webhooks:** the PIM is the single source of truth and pushes outward only.
- **Deleting products in WooCommerce:** deleting a product in the PIM does not delete it in the store.

---

## Assumptions
- The **SKU** is the unique, unchangeable business key. It is also how a product is matched in WooCommerce.
- Sync is **one-way**: PIM → WooCommerce.
- Single instance, **no authentication**, and an **in-memory H2 database** (data resets on restart).
- One currency, prices with 2 decimals.
- WooCommerce consumer-key Basic Auth needs **HTTPS** in real use. Plain `http` is only for local testing and WireMock.
- Mock modes are for offline demos and tests. They are not evidence of a working real integration.

---

## Architecture

```mermaid
flowchart TB
    Client(["Swagger UI / REST client"])

    subgraph API["API and service layer"]
        A["ProductController<br/>CRUD, /enrich, /sync,<br/>/sync/retry-failed"]
        B["ProductService<br/>CRUD + enrichment"]
        C["SyncService<br/>SKU lookup, create/update,<br/>status tracking"]
        H1["ContentHasher<br/>SHA-256 change detection"]
        F["WooCommerceMapper<br/>Product to WC v3 payload"]
        G[("ProductRepository<br/>H2 in-memory DB")]
    end

    subgraph Agent["AI enrichment agent"]
        D["EnrichmentAgent<br/>generate, validate,<br/>self-correct, max 3 tries"]
        E["EnrichmentValidator<br/>length, tag count,<br/>plain text rules"]
        H{{"LlmProvider<br/>Strategy interface"}}
        I["MockLlmProvider<br/>offline default"]
        J["OpenAiCompatibleLlmProvider<br/>Ollama / OpenAI / Groq"]
    end

    subgraph WC["WooCommerce integration"]
        K{{"WooCommerceClient<br/>Adapter interface"}}
        L["MockWooCommerceClient<br/>offline default"]
        M["HttpWooCommerceClient<br/>REST v3, 429/5xx backoff"]
    end

    N[["LLM endpoint"]]
    O[["WooCommerce store<br/>WireMock in tests"]]

    Client --> A
    A --> B
    A --> C
    B --> G
    C --> G
    B -->|"enrich"| D
    D -->|"validate"| E
    D -->|"generate"| H
    H -.->|"mode=mock"| I
    H -.->|"mode=live"| J
    J --> N
    C --> H1
    C --> F
    C -->|"findBySku / create / update"| K
    K -.->|"mode=mock"| L
    K -.->|"mode=http"| M
    M --> O

    classDef ui fill:#f0f9ff,stroke:#38bdf8,color:#1f2937
    classDef service fill:#f0fdf4,stroke:#4ade80,color:#1f2937
    classDef agent fill:#f5f3ff,stroke:#a78bfa,color:#1f2937
    classDef wc fill:#fdf4ff,stroke:#e879f9,color:#1f2937
    classDef external fill:#fefce8,stroke:#facc15,color:#1f2937

    class Client,A ui
    class B,C,F,G,H1 service
    class D,E,H,I,J agent
    class K,L,M wc
    class N,O external
```

---

## Design patterns and engineering decisions
- **Strategy (`LlmProvider`):** the agent does not know which model it talks to. `MockLlmProvider` is the offline default. `OpenAiCompatibleLlmProvider` works with Ollama, OpenAI, Groq or any OpenAI-style endpoint.
- **Adapter (`WooCommerceClient`):** hides the WooCommerce REST API behind three methods. `HttpWooCommerceClient` handles Basic Auth, timeouts and retries. `WooCommerceMapper` builds the v3 payload.
- **Repository (`ProductRepository`):** Spring Data JPA over H2.
- **Idempotent sync:** a known WooCommerce ID means update. An unknown ID means look up by SKU first, then create or update. So retries never create duplicates.
- **Change detection:** `ContentHasher` fingerprints the synced fields, and unchanged products return `SKIPPED_UNCHANGED`.
- **Failures are recorded, not thrown:** a failed sync ends as `FAILED` with a short error and never stays `PENDING`. `retry-failed` skips a product that hits a concurrent-edit conflict and carries on with the rest.
- **Concurrency:** `@Version` optimistic locking rejects stale saves. `ProductService.enrich()` is deliberately not transactional, so a slow LLM call does not hold a database connection.
- **Untrusted input:** product fields are treated as data. Control characters are stripped so a value cannot start a new prompt line, and the validation-feedback marker cannot be forged. Error messages kept in the database are generic, and details go to the log only.

---

## AI enrichment agent

```
product → build prompt → LLM → parse JSON → validate rules
                 ▲                                  │
                 └──── errors fed back (max 3) ◄────┘ if invalid
                                   │
                    still invalid → keep the original data (fallback)
```

- **Retried:** unparseable JSON and output that breaks the rules (for example a description under 40 characters, HTML in a field, or the wrong number of tags).
- **Not retried:** provider failures such as network errors, 401 or timeouts. There is nothing for the model to fix, so the agent falls back at once.
- **Safe fallback:** the pipeline never blocks on the model. The product keeps its raw data and a `lastError` explains why.
- **Demo behaviour:** in mock mode, any SKU starting with `DEMO-` gets a deliberately bad first answer so you can see the retry. **This is simulated, not real model output.**

---

## How to run (default mock mode)

**Prerequisites:** Java 21+ (Maven wrapper included).

1. Clone the repository:
   ```bash
   git clone https://github.com/adityapednekar1701-cloud/pim-woocommerce-sync/
   cd pim-woocommerce-sync
   ```
2. Start the app:
   ```bash
   # Linux / macOS
   ./mvnw spring-boot:run

   # Windows
   .\mvnw.cmd spring-boot:run
   ```
3. Open Swagger UI at **http://localhost:8080/swagger-ui.html**.
   - On startup, `DataSeeder` adds 4 sample products: `TSHIRT-001`, `MUG-002`, `BAG-003` and `DEMO-RETRY-001`.
   - **Demo tip:** call `POST /api/products/4/enrich` and watch the logs. The mock model fails validation on attempt 1 (description too short, simulated) and the agent corrects it on attempt 2.

---

## API endpoints

| Method | Path | What it does |
| :--- | :--- | :--- |
| `POST` | `/api/products` | Create a product from raw data |
| `GET` | `/api/products` | List all products |
| `GET` | `/api/products/{id}` | Get one product |
| `PUT` | `/api/products/{id}` | Update raw data (resets enrichment and status to `DRAFT`) |
| `DELETE` | `/api/products/{id}` | Delete a product (PIM only) |
| `POST` | `/api/products/{id}/enrich` | Run the AI enrichment agent |
| `POST` | `/api/products/{id}/sync` | Sync one product to WooCommerce |
| `POST` | `/api/products/sync/retry-failed` | Retry every product whose last sync failed |

## Product status flow

```
DRAFT ──enrich──► ENRICHED ──sync──► PENDING ──► SYNCED
  ▲                                      └──────► FAILED ──retry──► PENDING
  └──────────── edit (PUT) resets ───────────────────────
```

- If enrichment falls back, the status does not change and `lastError` explains why. The product can still be synced with its raw data.
- Unchanged `SYNCED` products return `SKIPPED_UNCHANGED` without calling the store.

---

## Quick API examples (`curl`)

```bash
# 1. List seeded products
curl http://localhost:8080/api/products

# 2. Run AI enrichment (self-corrects once on DEMO-RETRY-001 in mock mode)
curl -X POST http://localhost:8080/api/products/4/enrich

# 3. Sync (mock mode: action CREATED, wcId 1001, but nothing is sent to a real store)
curl -X POST http://localhost:8080/api/products/4/sync

# 4. Sync again with no changes: action SKIPPED_UNCHANGED
curl -X POST http://localhost:8080/api/products/4/sync
```

---

## How to run tests

```bash
# Linux / macOS
./mvnw test

# Windows
.\mvnw.cmd test
```

No API keys or network are needed.

- **`EnrichmentAgentTest` (unit):** self-correction retries, fallback after repeated bad output, immediate fallback when the provider fails (with no detail leaks), HTML rejection, and prompt-injection and marker-forging defence.
- **`SyncServiceTest` (unit):** create then update without duplicates, skipping unchanged products, adopting an existing store product by SKU, `FAILED` instead of exceptions, and retrying failed products.
- **`PimEndToEndIntegrationTest` (end-to-end):** runs the real controllers, services, agent, JPA/H2 and the real `HttpWooCommerceClient` against a **WireMock** store. It checks Basic Auth, the v3 JSON payload, `POST` then `PUT` with no duplicate, `503` retry with backoff, a permanently down store ending in `FAILED` and recovering on re-sync, an unreadable `200` response, and adopting an existing SKU.

---

## Configuration

Defaults are in `src/main/resources/application.properties`. Override them with environment variables.

| Environment variable | Default | Description |
| :--- | :--- | :--- |
| `APP_LLM_MODE` | `mock` | `live` calls an OpenAI-compatible `/chat/completions` API |
| `APP_LLM_BASE_URL` | `http://localhost:11434/v1` | Base URL, e.g. `https://api.groq.com/openai/v1` or local Ollama |
| `APP_LLM_MODEL` | `llama3.1` | Model name, e.g. `llama-3.3-70b-versatile` |
| `LLM_API_KEY` | *(empty)* | Bearer key for hosted providers |
| `APP_WC_MODE` | `mock` | `http` sends real REST v3 calls to WooCommerce |
| `WC_BASE_URL` | `http://localhost:8081` | WooCommerce store URL (use HTTPS in real use) |
| `WC_CONSUMER_KEY` | *(empty)* | WooCommerce REST API consumer key |
| `WC_CONSUMER_SECRET` | *(empty)* | WooCommerce REST API consumer secret |

**Run with a live LLM (example: Groq)**
```bash
export APP_LLM_MODE=live
export APP_LLM_BASE_URL=https://api.groq.com/openai/v1
export APP_LLM_MODEL=openai/gpt-oss-20b
export LLM_API_KEY=<your-key>
./mvnw spring-boot:run
```

**Run with local Ollama:** run `ollama pull llama3.1`, set `APP_LLM_MODE=live`, and keep the default base URL.

**Live test result:** the enrichment agent was run against `<provider / model>` in live mode. `<add a screenshot or a short log snippet here, and note honestly how many attempts the real model needed>`.

---

## How AI was used to build this

https://github.com/adityapednekar1701-cloud/pim-woocommerce-sync/blob/main/AI.md

- **Tools used:** `<e.g. Claude, Copilot, Cursor>`
- **Where it helped:** `<e.g. design review, test scenarios, WireMock cases, documentation>`
- **Where I corrected it:** `<1-2 real examples, e.g. a prompt-sanitiser bug where nested markers could be rebuilt after removal, found in review and fixed with a loop>`
- **AI inside the product:** the enrichment agent is a bounded generate → validate → self-correct loop (max 3 attempts) with a safe fallback.

---

## Known limitations and future improvements
- **WooCommerce verification:** sync, Basic Auth and retry behaviour are verified against **WireMock**, not a live WordPress store. 
- **Single-step agent:** the agent has no tools and does not plan. A future version could add a groundedness check, for example flagging numbers or units in the output that are not in the input.
- **Attribute handling:** enrichment replaces the product's attributes with the model's normalised ones. Raw attributes are not kept separately.
- **Retry edge case:** if a create request times out after WooCommerce already created the product, the retry can end in `FAILED`. The next sync recovers it through the SKU lookup.
- **No authentication, in-memory database, one-way sync only.**
- **Async processing:** moving enrichment and batch sync onto a queue (for example Kafka) would help large catalogs.
- **Taxonomy:** WooCommerce tags and categories need numeric term IDs, which v1 does not resolve.