# AI Usage

This project was built with AI tools as accelerators for planning, code generation and review. I reviewed the output myself, ran the tests, and corrected the mistakes described below.

## Tools used

| Tool | What I used it for |
| :--- | :--- |
| **Claude** | Planning the design, generating code and tests, and reviewing the code against the hackathon scoring criteria |
| **ChatGPT** | Writing and polishing the README |
| **External LLM API (`<Groq / Grok, confirm which>`)** | The live model inside the product: it powers the enrichment agent in `live` mode |

## How AI helped

1. **Planning:** choosing the overall design for a PIM → WooCommerce integration: the Strategy pattern for the LLM provider, the Adapter pattern for the WooCommerce client, and idempotent sync using a SKU lookup and a content hash.
2. **Generating code:** the enrichment agent loop, the validator, the WooCommerce client with retries, and the unit and WireMock end-to-end tests.
3. **Reviewing code:** checking the code against the scoring criteria, which found a prompt-sanitiser bug (a nested "VALIDATION FEEDBACK:" marker could be rebuilt after removal) and a batch-retry bug (one conflicting product stopped the whole retry run). I fixed both.

## Where I caught and fixed AI mistakes

**API keys added to the code.** An AI tool mistakenly added API keys directly into the code. I removed them and moved all secrets to environment variables (`LLM_API_KEY`, `WC_CONSUMER_KEY`, `WC_CONSUMER_SECRET`). `application.properties` now only reads them from the environment, so no secret is stored in the repository.

## AI inside the product (agentic AI)

The product uses AI itself, not only during development. The `EnrichmentAgent` takes a messy product and works in a loop:

1. **Generate:** it sends the product's name, description and attributes to the LLM and asks for a JSON answer with a clean title, a description, tags and normalised attributes.
2. **Validate:** `EnrichmentValidator` checks the answer against explicit rules: title and description length, 2 to 8 tags, no HTML, and sensible attributes.
3. **Self-correct:** if the answer is invalid JSON or breaks a rule, the agent sends the specific errors back to the model and asks again. It tries at most 3 times.
4. **Safe fallback:** if all attempts fail, it keeps the original product data and records the reason, so the pipeline never blocks on the model. If the provider itself is down (network error, 401, timeout), it falls back immediately because there is nothing the model can fix.

**Safety:** product fields are treated as data, never instructions. Control characters are stripped so a field cannot start a new prompt line, and the feedback marker cannot be forged.

**Mock vs live:** by default the app uses a mock LLM so it runs offline. The mock deliberately gives a bad first answer for `DEMO-` SKUs so the retry is easy to demo. That behaviour is simulated. The same loop was also tested against a real model.

**Live test:** provider and model `<name>`, attempts needed `<number>`. `<attach a screenshot or log snippet>`.

## What I verified myself
- Ran `./mvnw test`: `<result, e.g. BUILD SUCCESS, X tests passed>`
- Ran the enrichment agent against the live LLM API: `<result>`