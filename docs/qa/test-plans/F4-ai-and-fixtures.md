# Test Plan: F4-ai-and-fixtures
> Source: `feature_list.json` F4; DECISIONS.md "Tests use recorded model
> outputs", "Enrich documents at indexing time", "Chunked embeddings",
> "External embedding API (OpenAI)"; ARCHITECTURE.md "Request flows"
> (`POST /clients/{id}/documents` steps 3-5), "Running without an OpenAI
> key", "Testing"; docs/TESTING.md "Fakes and fixtures". Depth: standard.
> Date: 2026-12-17.

## Behaviour

`ai` holds every Spring AI use. `Chunker` splits content into ~400-token
chunks with 50 overlap and adds one profile chunk (summary, type, tags) when
enrichment succeeded; the title prefixes only the embedded text.
`EnrichmentGateway` returns summary, document type and 3-8 tags in one call
with structured output. `EmbeddingGateway` embeds a batch. A blank or
`not-set` key makes both gateways throw `AiUnavailableException` without a
model call, and startup logs a warning; any model failure becomes the same
exception. Tests replay recorded OpenAI outputs.

## Assumptions

- Spring AI 2.1 `TokenTextSplitter` has `withChunkOverlap` (checked with
  javap); its defaults are chunk size 800, overlap 0, and a minimum chunk
  length to embed that drops very short text.
- The real fixture file comes from the human's `./gradlew recordFixtures`.
- "One batch call" is not asserted literally: Spring AI's `embed(List)`
  splits a batch by its token budget, so a 100,000-character document may
  take several calls. G2 asserts the outcome: every text, in input order.
- Enrichment receives the whole content (up to 100,000 characters, about
  25,000 tokens), which a small chat model's context holds.

## Scenarios

| ID | Scenario | Priority | Level | Defect it catches |
| --- | --- | --- | --- | --- |
| C1 | "Hi" (2 chars) gives exactly one chunk | P1 | unit | short document dropped by the minimum chunk length |
| C2 | exactly 400 tokens gives 1 chunk; 401 gives 2 | P1 | unit | wrong chunk size |
| C3 | long text: neighbouring chunks share 50 tokens | P1 | unit | overlap left at the default 0 |
| C4 | content chunk `content` has no title; `embeddingText` is title plus content | P1 | unit | title in snippets, or missing from embeddings |
| C5 | profile chunk text assembled exactly, its embedded text without the title; none when enrichment is absent; content chunks indexed 0..n-1, the profile chunk index 0 of its own kind | P1 | unit | profile from null, wrong format, or an index clash on `UNIQUE (document_id, kind, chunk_index)` |
| C6 | line breaks survive in chunk content | P2 | unit | splitter replaces newlines, snippets degrade |
| C7 | 100,000 characters: the last chunk ends with the content's end | P2 | unit | silent truncation by the chunk cap |
| C8 | a different `app.chunking.chunk-tokens` and `overlap-tokens` changes the chunk size and overlap | P2 | unit | sizes hard-coded, config ignored |
| K1 | the shared real-key check: `""`, `"   "`, `not-set`, `" not-set "` unusable; `test`, `sk-...` usable; `DemoStartupCheckTest` stays green unchanged | P1 | unit | the gateways and the demo check disagreeing on what a real key is |
| G1 | key `""`, `"   "`, `not-set`: `AiUnavailableException`, zero model calls; key `test` reaches the model | P1 | unit | OpenAI called without a key, or a usable key blocked |
| G2 | vectors come back in input order; wrong count or dimension other than 1536 throws | P1 | unit | chunks paired with the wrong vectors; DB error instead of 503 |
| G3 | model exception becomes `AiUnavailableException` in both gateways | P1 | unit | raw exception surfaces as 500 |
| G4 | 2 tags fail, 3 and 8 pass, 9 fail; blank summary, blank type, a blank tag or malformed JSON fail | P1 | unit | junk enrichment stored |
| G5 | unusable key logs a startup warning; a real-looking key does not | P2 | integration | silent start without a key |
| G4b | the prompt carries the instructions, the title and the whole content; output with a missing or null field fails | P1 | unit | enrichment built from the title alone; a null field surfacing as a 500 |
| G7 | the real OpenAI beans in the recorder's context use `text-embedding-3-small` and `gpt-5-mini` and send no temperature | P1 | component | a model drift under the recordings; gpt-5 rejecting a temperature |
| G6 | in a `@SpringBootTest` the `EmbeddingModel` and `ChatModel` beans are the fakes | P1 | integration | a test reaching the real OpenAI |
| F1 | a recorded text returns its recording (embedding and chat) | P1 | unit | fake serves the wrong output |
| F2 | an unrecorded text fails, naming the text | P1 | unit | stale fixture passing silently |
| F3 | failure switch: the next call throws; after reset calls work again; the test listener calls the reset after every test | P1 | unit | switch inert or leaking into other tests |
| F4 | deterministic mode: same text same vector, other text other vector, 1536 dims, canned enrichment valid | P2 | unit | unstable validation tests |
| R1 | the recorder, run over the corpus with a stub model, produces recordings through which the gateways replay every corpus document and query without an unrecorded-text failure | P1 | component | recorder capturing different texts than the app sends |

## Review (qa-pilot:plan-tests, review mode)

Added C8 and K1, the profile and index sides of C5, the blank type and tag
sides of G4, the listener side of F3, and the batch and enrichment
assumptions.

## Audit

See `docs/qa/audit-report-F4.md`: G4b came from the audit and the
coverage report, G6 now covers both models.

## Not test-first

- `./gradlew recordFixtures`: run only by the human; the agent checks it is
  listed by `./gradlew tasks` and reviews its wiring; R1 covers its logic.
- `corpus.json`: reviewed by reading against the feature notes.
- After the human records: a test on the committed file (every corpus text
  recorded, 1536 dimensions), then `./gradlew check` on it.

## Out of scope

- Document creation, search and ranking (F5-F8).
- Retries and timeouts of the OpenAI client (Spring AI defaults).
