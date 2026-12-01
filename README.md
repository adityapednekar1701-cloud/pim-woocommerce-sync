# PIM to WooCommerce Sync

Spring Boot 3 (Java 21) service that takes messy product data, enriches it with an AI agent,
and syncs it to WooCommerce without creating duplicates.

> Starter skeleton. Fill in the assumptions, scope and diagram sections before submitting.

## Run

```bash
mvn spring-boot:run     # app on http://localhost:8080
mvn test                # unit tests (no network, no API keys)
```

Swagger UI: http://localhost:8080/swagger-ui.html
H2 console: http://localhost:8080/h2-console (JDBC URL `jdbc:h2:mem:pimdb`, user `sa`)

Create a Maven wrapper once with `mvn -N wrapper:wrapper`, then use `./mvnw` instead of `mvn`.

## Offline by default

| Property | Default | Other value |
|---|---|---|
| `app.llm.mode` | `mock` (`MockLlmProvider`) | `live` (OpenAI-compatible: Ollama, OpenAI, Groq) |
| `app.wc.mode` | `mock` (`MockWooCommerceClient`) | `http` (real WooCommerce REST v3) |

Live mode reads `LLM_API_KEY`, `WC_BASE_URL`, `WC_CONSUMER_KEY`, `WC_CONSUMER_SECRET` from the environment.

## Layers

```
controller/                  REST API, error handling
service/                     ProductService (CRUD, enrich), SyncService (idempotent sync), ContentHasher
agent/                       LlmProvider (Strategy), EnrichmentAgent (generate, validate, self-correct), EnrichmentValidator
integration/woocommerce/     WooCommerceClient (Adapter), mock + HTTP implementations, WooCommerceMapper
model/ dto/ repository/      JPA entity, request/response records, Spring Data repository
```

## Endpoints

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/products` | create from raw data |
| GET | `/api/products`, `/api/products/{id}` | read |
| PUT / DELETE | `/api/products/{id}` | update raw data (resets enrichment) / delete |
| POST | `/api/products/{id}/enrich` | run the AI agent |
| POST | `/api/products/{id}/sync` | create or update in WooCommerce |
| POST | `/api/products/sync/retry-failed` | retry every FAILED product |

Seeded products include `DEMO-RETRY-001`: the mock LLM returns a too-short description on the
first attempt (simulated), so the logs show the agent rejecting it and correcting itself on attempt 2.

## Sync rules

1. Known WooCommerce id: update.
2. Unknown id: look the SKU up first; update if found, otherwise create and store the new id.
3. Unchanged content (SHA-256 of the synced fields): skipped.
4. Any WooCommerce failure sets the product to `FAILED` with the error recorded; nothing is thrown.

## Assumptions and limitations

- _To fill in:_ scope, out-of-scope, assumptions.
- Simple products only. Tags and categories are not sent (WooCommerce takes them by id).
- Sync is verified against the in-memory mock; `HttpWooCommerceClient` has not been run against a live store.
