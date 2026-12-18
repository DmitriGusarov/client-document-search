# Test Plan: F5-add-document
> Source: `feature_list.json` F5; docs/brief.pdf (`POST /clients/{id}/documents`,
> `Document` schema); ARCHITECTURE.md "Errors", "Data model", "Request flows"
> (`POST /clients/{id}/documents`), "Running without an OpenAI key",
> "Configuration", "Tests"; DECISIONS.md "Enrich documents at indexing time",
> "Chunked embeddings", "Persistence with Spring JdbcClient", "Tests use
> recorded model outputs", F4 entry. Depth: standard. Date: 2026-12-18.

## Behaviour

`POST /clients/{id}/documents` with `title` and `content` (both required,
not blank) stores a document for an existing client. Order: content over
`app.documents.max-content-length` (100,000 characters) gives 400, then an
unknown client gives 404, both before any model call. Enrichment
(summary, type, 3-8 tags) may fail: the failure is logged and the document
is stored without them and without a profile chunk. The chunks are embedded
in one gateway call; if that fails, 503 and nothing is stored, and with no
key the 503 says the key is not set. One `@Transactional` repository method
inserts the document with its `tsv` (title, summary, type, tags weight A;
content weight B) and batch-inserts the chunks (content without the title
prefix, the vector of the title-prefixed text). 201 returns the brief's
`Document` (`id`, `client_id`, `title`, `content`, `created_at`) plus
`summary`, `document_type` and `tags` (null, null and `[]` when enrichment
failed).

## Assumptions

- "Characters" means Unicode code points, as Postgres `length()` counts
  them; an emoji is one character, not two UTF-16 units.
- A failed enrichment returns `summary: null`, `document_type: null`,
  `tags: []` (the fields stay in the body, like a client's null
  `description`).
- The 503 body never carries the model's error text (it may echo request
  details); the cause goes to the log. Only the missing-key case gets a
  specific message.
- The failure switch fails the next call of either model. Failing the
  embedding after a successful enrichment needs a switch for embeddings
  only; F5 adds `failNextEmbeddingCall()` to `FakeOpenAi` (test-first in
  `FakeOpenAiTest`).

## Scenarios

Contexts: the shared one (recorded fixtures, opt-in deterministic mode), one
with `app.documents.max-content-length=50`, one with the key `not-set`.

| ID | Scenario | Priority | Level | Defect it catches |
| --- | --- | --- | --- | --- |
| D1 | recorded: the utility bill ("Electricity bill March") for an existing client gives 201 with `id`, `client_id` = path id, `title`, `content`, `created_at` (date-time, equal to the row's), and the recorded `summary`, `document_type`, `tags`; one `documents` row with the same values; `tsv` has a title word, a tag word ("proof"), a summary-only word and the type (a fourth weight-A position of "electr") at weight A, and a content-only word at weight B; one `content` chunk (index 0, content = the document content) and one `profile` chunk (index 0) | P1 | integration | a field missing or misnamed; enrichment not stored; `tsv` missing title, summary, type, tags or weights; title prefix stored in chunk content |
| D2 | recorded: the two-chunk "Investment review Q3": the first content chunk starts the content and the second ends it; each stored chunk's `embedding` equals the recording of its own embedded text (title + chunk content for content chunks, the profile text for the profile chunk); indexes 0, 1 and profile 0 | P1 | integration | vectors attached to the wrong chunks; title not embedded; profile vector swapped |
| D3 | deterministic, limit 50: content of 49 and 50 characters gives 201, 51 gives 400 naming the limit with no model call and no row | P1 | integration | off-by-one at the limit; limit read from a constant; check after the model call |
| D4 | deterministic, limit 50: 50 emoji (100 UTF-16 units) gives 201 | P2 | integration | counting UTF-16 units instead of characters |
| D5 | deterministic, limit 50: 51 characters for an unknown client gives 400, not 404 | P1 | integration | 404 checked before the length |
| D6 | `title` or `content` missing, `""` or `"   "` gives 400 with `errors[].field` naming it and no row | P1 | integration | blank fields accepted; wrong field reported |
| D7 | malformed UUID in the path gives 400 `ProblemDetail` | P1 | integration | 500 or 404 for a bad id |
| D8 | unknown client gives 404 `ProblemDetail` with zero model calls and no rows | P1 | integration | OpenAI called (and paid) before the client check; FK error as 500 |
| D9 | the chat model fails (failure switch, deterministic): 201 with `summary` null, `document_type` null, `tags` `[]`; the row has them null and empty; only content chunks; `tsv` still holds a title word and a content word; the failure is logged | P1 | integration | enrichment failure fails the request; a NULL `tsv` (null summary concatenated) giving 500; a profile chunk from nothing; failure swallowed silently |
| D10 | the embedding model fails after enrichment (`failNextEmbeddingCall`, deterministic): 503 `ProblemDetail` without the model's error text; no rows in either table; the cause is logged with the title | P1 | integration | 500 instead of 503; a document stored without chunks; internals leaked |
| D11 | key `not-set`: 503 whose detail says `OPENAI_API_KEY` is not set; zero model calls; no rows | P1 | integration | generic 503 that hides the fix; a model call without a key |
| D12 | repository: inserting a document whose chunks clash on `(kind, chunk_index)` throws and leaves no `documents` row | P1 | integration (repository) | the document committed without its chunks (no transaction, or two transactions) |
| L1 | the app context's `app.documents.max-content-length` is 100,000 | P2 | integration | a wrong default hidden by D3's override |
| F1 | `failNextEmbeddingCall()` makes the next embedding call throw, leaves chat calls working, and is cleared by `reset()` | P1 | unit | the switch fails the wrong model or leaks into the next test |

## Out of scope

- Concurrency and duplicate documents: the brief allows duplicates, and
  documents are never updated.
- Search over the stored rows (F6-F8); D1 checks the `tsv` weights that F7
  will rank on.
- A client deleted mid-request: there is no delete API; the foreign key
  would still refuse the insert.

## Not test-first, verified by running

- Flyway V2 (extension, tables, indexes): every integration test migrates
  from an empty database; the indexes (`documents_client_id_idx`,
  `documents_tsv_idx` GIN, `document_chunks_embedding_idx` HNSW with
  `vector_cosine_ops`) are checked once with a `pg_indexes` query and
  recorded as evidence.
- `scripts/e2e.sh` (add the utility bill: 201 with a non-null summary;
  unknown client: 404; blank title: 400) against the compose stack with the
  human's key in `.env`.
- The architecture rules (`./gradlew check`) for the transaction boundary.

## Review (qa-pilot plan-tests, 2026-12-18)

Applied: D1 also checks summary and type at weight A; D9 checks the `tsv`
without enrichment (a NULL summary must not null the whole vector); L1
checks the default limit, which D3 overrides; D6b covers an unreadable
body. No redundant scenarios found.

## Audit (qa-pilot audit, 2026-12-18)

Report: `docs/qa/audit-report-F5.md`. Changes to this plan: D2 also checks
that each content chunk holds its own slice; D1 checks the type through
the fourth weight-A position of "electr" on the recorded bill, so no
indexing test uses deterministic mode; L1 reads the limit from the app
context, so a value in configuration is caught too; D10 checks the log;
D6b was dropped (CreateClientTest covers the same handler); D6 and D7 no
longer count model calls (a 400 from Spring MVC never reaches the service).
