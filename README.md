# Client and document search

A REST service for wealth advisors: register clients, attach documents to
them, and search both with one query. Built for the Nevis backend home
assignment (`docs/brief.pdf`).

- **Clients** are found by every word of the query in their first name, last
  name, email or description: "NevisWealth" finds
  `john.doe@neviswealth.com`.
- **Documents** are found by meaning and by keyword: "address proof" finds
  utility bills whose text never uses those words. They match by keyword
  too, but only through the "proof of address" tag the LLM gave them. Each document is summarized,
  typed and tagged by an LLM when it is added (the brief's optional
  summary); if that call fails, the document is stored without them and
  stays searchable.

Java 21, Spring Boot 4.2, Spring AI 2.1 with OpenAI, Postgres with pgvector.

## The API

| Endpoint | Does | Errors |
| --- | --- | --- |
| `POST /clients` | registers a client, 201 | 400 invalid body (including a field over its length limit or with a NUL character), 409 email already used (any letter case) |
| `POST /clients/{id}/documents` | adds a document, enriched and embedded, 201 | 400 invalid body, content over 100,000 characters or a malformed id; 404 unknown client; 503 no OpenAI key or the embedding call failed (nothing is stored) |
| `GET /search?q=` | clients (best matches first, 10 per page through `client_offset`, the total in `X-Total-Clients`, a `Link` to the next page), then documents on the first page, in one list, 200 | 400 missing or blank `q`, `q` over 500 characters, or `client_offset` outside 0 to 1,000 |

JSON is snake_case and errors are RFC 9457 problem details, including an
unexpected 500. Length limits per field are in `DECISIONS.md`, "Length
limits and NUL in request fields". A search waits at most 2 s for OpenAI,
then answers by keyword alone with `X-Search-Mode: keyword-only`. With an access
key configured (the demo), every API request needs `X-API-Key`, otherwise
401; Swagger UI, the OpenAPI document and the health check stay open.
Swagger UI is at `/swagger-ui.html`, the OpenAPI document at `/v3/api-docs`.
Both carry examples and every error response.

### Examples

These are real responses from one run on a fresh local stack: `scripts/seed.sh`,
then the requests below (long snippets and summaries cut with `…`). The
Swagger UI examples come from the same run.

Register a client:

```bash
curl -s -X POST localhost:8080/clients -H 'Content-Type: application/json' -d '{
  "first_name": "John", "last_name": "Doe", "email": "john.doe@neviswealth.com",
  "description": "Prefers calls in the morning.",
  "social_links": ["https://www.linkedin.com/in/john-doe"]}'
```

```json
{
  "id": "44a55837-ebb9-4997-ba0f-a9179b7a57c9",
  "first_name": "John",
  "last_name": "Doe",
  "email": "john.doe@neviswealth.com",
  "description": "Prefers calls in the morning.",
  "social_links": ["https://www.linkedin.com/in/john-doe"]
}
```

Add a document to that client, with the `id` from your own response (takes
a few seconds: one LLM call and the embeddings):

```bash
CLIENT_ID='<id from the response above>'
curl -s -X POST "localhost:8080/clients/$CLIENT_ID/documents" \
  -H 'Content-Type: application/json' -d '{"title": "Utility bill",
  "content": "Stadtwerke Muenchen. Customer: John Doe, Leopoldstrasse 12, 80802 Muenchen. Gas and electricity for February. Amount due: EUR 94.20."}'
```

```json
{
  "id": "8ea3e9cd-9a4c-46a5-9fac-f29cce27ad1d",
  "client_id": "44a55837-ebb9-4997-ba0f-a9179b7a57c9",
  "title": "Utility bill",
  "content": "Stadtwerke Muenchen. Customer: John Doe, Leopoldstrasse 12, 80802 Muenchen. Gas and electricity for February. Amount due: EUR 94.20.",
  "created_at": "2026-12-21T16:06:19.98374Z",
  "summary": "A Stadtwerke Muenchen bill for gas and electricity for February, addressed to John Doe at Leopoldstrasse 12, Muenchen. It shows an amount due of EUR 94.20.",
  "document_type": "utility bill",
  "tags": ["proof of address", "gas", "electricity", "utility expenses", "amount due"]
}
```

The brief's client example, `GET /search?q=NevisWealth` (the response
carries `X-Total-Clients: 2`):

```json
[
  {
    "type": "client",
    "id": "44a55837-ebb9-4997-ba0f-a9179b7a57c9",
    "first_name": "John",
    "last_name": "Doe",
    "email": "john.doe@neviswealth.com",
    "description": "Prefers calls in the morning.",
    "social_links": ["https://www.linkedin.com/in/john-doe"],
    "matched_fields": ["email"]
  },
  { "type": "client", "first_name": "Lena", "email": "lena.keller@neviswealth.com", "matched_fields": ["email"], "…": "…" },
  {
    "type": "document",
    "title": "Investment review Q3",
    "snippet": "Quarterly investment review for the Keller family portfolio, third quarter. This review covers performance, allocation, risk and the actions agreed with the client during the meeting held at the NevisWealth office in Zurich. …",
    "matched_by": ["semantic", "keyword"],
    "…": "…"
  }
]
```

The brief's document example, `GET /search?q=address%20proof`. No bill's
text contains "address" or "proof": each is found by meaning, and by
keyword through the "proof of address" tag its enrichment added. The bank
statement and the passport sit near the similarity threshold, so whether
they are listed changes from one seed to the next (`DECISIONS.md`, "What
the similarity threshold can and cannot show"):

```json
[
  {
    "type": "document",
    "id": "8ea3e9cd-9a4c-46a5-9fac-f29cce27ad1d",
    "client_id": "44a55837-ebb9-4997-ba0f-a9179b7a57c9",
    "title": "Utility bill",
    "document_type": "utility bill",
    "summary": "A Stadtwerke Muenchen bill for gas and electricity for February, addressed to John Doe at Leopoldstrasse 12, Muenchen. It shows …",
    "created_at": "2026-12-21T16:06:19.98374Z",
    "snippet": "Stadtwerke Muenchen. Customer: John Doe, Leopoldstrasse 12, 80802 Muenchen. Gas and electricity for February. Amount due: EUR 94.20.",
    "matched_by": ["semantic", "keyword"]
  },
  { "type": "document", "title": "Electricity bill March", "matched_by": ["semantic", "keyword"], "…": "…" },
  { "type": "document", "title": "Utility bill Q1", "matched_by": ["semantic", "keyword"], "…": "…" },
  { "type": "document", "title": "Bank statement April", "matched_by": ["semantic"], "…": "…" },
  { "type": "document", "title": "Passport scan", "matched_by": ["semantic"], "…": "…" }
]
```

How to read a search result:

- Clients come first (10 per page, best matches first: an exact field,
  then a word start, then inside a word), then documents on the first page
  (at most 20, best first). Client and document scores are not comparable,
  so the two groups are never interleaved.
- `matched_fields` names the client fields a query word matched.
- `matched_by` says how a document was found: `semantic` (its embedding is
  close to the query's) and/or `keyword` (Postgres full-text search over
  title, summary, type, tags and content). The bills match "address proof"
  by keyword only through their LLM enrichment: the tag "proof of address"
  and, for John Doe's bill, "addressed" in the summary.
- `snippet` is the matching part of the text: the closest chunk for a
  semantic hit, the passage around the matched words for a keyword hit.
- The response header `X-Search-Mode: keyword-only` means the query could
  not be embedded (no key, or OpenAI failed), so documents were found by
  keyword alone.

## Run it

Needs Docker; `scripts/seed.sh` also needs python3, and the tests a JDK 17
or later to start Gradle (Gradle downloads JDK 21 and runs the build on it). Everything runs
in compose:

```bash
cp .env.example .env              # then set OPENAI_API_KEY and POSTGRES_PASSWORD
docker compose up --build         # app on http://localhost:8080
./scripts/seed.sh http://localhost:8080   # the sample clients and documents
```

**With an OpenAI key** everything works. Adding a document makes one call to
`gpt-6-luna` and one embedding call to `text-embedding-3-small`, a fraction
of a cent; each search makes one embedding call.

**Without a key** (leave `OPENAI_API_KEY` empty) the app still starts:
client creation and client search work, document search is keyword-only
(with the header above), and adding a document returns 503 saying the key is
not set. So `scripts/seed.sh` and `scripts/e2e.sh` need a key: both add
documents. The demo below has everything without a local key.

Set `POSTGRES_PASSWORD` before the first start: Postgres keeps the first
password in its volume.

### Tests

```bash
./init.sh            # first run: downloads JDK 21, resolves dependencies, runs ./gradlew check
./gradlew check      # Spotless, all tests, ArchUnit rules, coverage report
./scripts/e2e.sh http://localhost:8080   # the golden journey against a running stack
```

`./gradlew check` needs Docker (Testcontainers runs Postgres with pgvector)
and never calls OpenAI: the fake models replay recorded OpenAI outputs from
`src/test/resources/fixtures/openai-recordings.json`, so both brief examples
are proven on real embeddings, offline. Almost 300 tests: unit tests for
fusion, ranking, snippets, chunking and escaping, integration tests per
endpoint behaviour, ArchUnit layer rules. See `docs/TESTING.md`.

## Demo

The demo URL and the access key are sent with the submission. The demo is
seeded with `scripts/seed.sh`, and Swagger UI is at
`<demo-url>/swagger-ui.html`. In Swagger UI, press **Authorize** and paste
the key; with curl, add `-H 'X-API-Key: <key>'`. To run the golden journey
against it: `./scripts/e2e.sh <demo-url> <key>`.

John Doe and his utility bill, the brief's example, are not part of
`seed.sh`: they were added with the two `POST` requests under "Examples".
Clients named John Doe with an `e2e-...` email come from runs of `e2e.sh`.

The demo is plain HTTP on one EC2 instance, as no domain is available for a
TLS certificate: the key travels in clear text. It is a demo-only key over
sample data, rotated after the review; the OpenAI account has a spending
limit, and the instance is stopped after the review.

## Design and trade-offs

Every decision, with its reason and the rejected alternatives, is in
`DECISIONS.md`; the structure, data model and request flows are in
`ARCHITECTURE.md`. The main ones:

- **Hybrid document search.** Embeddings find synonyms ("address proof" and
  "utility bill") but miss exact strings such as an invoice number;
  full-text search is the reverse. Both run on every query and are merged
  with Reciprocal Rank Fusion (k = 60), which combines ranks, so the two
  incomparable scores never need normalizing.
- **Enrichment at indexing time.** When a document is added, one LLM call
  returns a summary, a type and tags ("proof of address"). They are
  embedded as an extra chunk and indexed for keywords. This puts domain
  knowledge into the index once, instead of an LLM call on every search.
- **Chunked embeddings.** Documents are split into ~400-token chunks with
  overlap, plus one chunk of the summary, type and tags; a document scores
  by its best chunk, and its snippet is its closest content chunk.
- **A calibrated similarity threshold** (0.25) decides whether a document is
  a semantic hit at all. It was set from the recorded scores: unrelated
  queries reach 0.221, the bill for "address proof" 0.279. The margin is
  thin; the table and the limits are in `DECISIONS.md`.
- **Lexical client search.** Names and emails are exact strings, so client
  search is case-insensitive substring matching on every word, with `%`,
  `_` and `\` matched literally.
- **One typed list.** The brief types the search response as an array, so
  each item has a `type` (`client` or `document`).
- **Plain Spring JDBC with SQL**, Flyway migrations, a layered structure per
  domain (`client`, `document`, `search`) with dependency rules enforced by
  ArchUnit. No transaction is ever open while OpenAI is called.
- **Only the brief's three endpoints.** No GET or DELETE endpoints, so
  creation returns the created object and no `Location`.

## Production path

The demo is deliberately small. For real client data:

- **TLS** terminated at an Application Load Balancer with an ACM
  certificate, and real authentication (OIDC for advisors) instead of one
  shared key.
- **ECS Fargate** for the app and **RDS for PostgreSQL** with pgvector,
  instead of one EC2 instance running both; secrets in Secrets Manager.
- **Keep client data inside the company's cloud account:** embeddings and
  enrichment through Amazon Bedrock behind the same Spring AI interfaces,
  or a zero-data-retention agreement with the provider, or a self-hosted
  embedding model. Today document text is sent to OpenAI.
- **Asynchronous indexing:** adding a document takes seconds; a queue and a
  status field would return at once and retry OpenAI failures.

Next steps: authorization per advisor (a client belongs to an advisor),
GET and DELETE endpoints, paging for documents, recalibrating the threshold on real
queries, and an evaluation set for search quality.

## How this repo was built

The service was built with Claude Code under a written harness, kept in the
repo on purpose:

- `CLAUDE.md`: the agent's rules: hard constraints (never read `.env`,
  default tests never call OpenAI, never weaken a test), human-only actions
  (pushes, deploys, recording fixtures), the definition of done.
- `feature_list.json`: the only source of scope, twelve features and two
  reviews worked one at a time, each with its verification commands and the
  evidence that they passed.
- `PROGRESS.md`, `DECISIONS.md`, `docs/failure-log.md`: the state between
  sessions, the reasons behind each choice, and every failed or reworked
  step.
- F1 to F9 each started with a test plan reviewed against the requirements
  (`docs/qa/test-plans/`); F10 to F12 started from the findings of an
  independent review (`docs/review/`). Code was built test-first, then audited
  by independent reviewer agents (the `docs/qa/audit-report*.md` files) and
  checked by mutation testing: the core logic was deliberately broken in
  throwaway copies to prove that a test fails.

## Repository map

| Path | What |
| --- | --- |
| `src/main/java/com/nevis/searchservice/` | `client`, `document`, `search` domains; `ai` (OpenAI gateways, chunker); `common` |
| `src/main/resources/db/migration/` | Flyway schema |
| `src/test/` | tests; `fixtures/` holds the corpus and the recorded OpenAI outputs |
| `scripts/` | `seed.sh` (demo data), `e2e.sh` (golden journey) |
| `docs/` | testing, deploy, engineering rules, QA plans and audits, the brief |
