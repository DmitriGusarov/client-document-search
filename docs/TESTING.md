# Testing

Read when: planning or writing tests for a feature, or deciding whether
something should be built test-first.

## Test-first or verified by running

- Test-first (TDD): domain logic, validation, error mapping, SQL, the HTTP
  contract. For each behaviour: write the test, see it fail for the right
  reason, write the minimum code, refactor with the tests green, commit.
- Verified by running: build configuration, Dockerfile, compose, CI,
  scripts, the fixture recorder, deployment. Record the command and its
  result as evidence in feature_list.json.

## Levels

| Level | What | Where |
| --- | --- | --- |
| Unit | Pure logic, no Spring: RRF, LIKE escaping, snippet choice, chunking | `src/test/java`, next to the class under test |
| Integration | `@SpringBootTest`, MockMvc, Testcontainers (`pgvector/pgvector`) | `src/test/java`, one class per endpoint behaviour |
| Architecture | ArchUnit rules from ARCHITECTURE.md | `src/test/java/<root>/architecture/ArchitectureTest.java` |
| End to end | `scripts/e2e.sh <base-url> [access-key]` against a running stack | runs locally and against the demo, not in CI |

Integration tests assert the HTTP status, the response body and the database
rows. Each feature that changes the API extends `e2e.sh`.

## Fakes and fixtures

- Only Spring AI's `EmbeddingModel` and `ChatModel` are faked. Nothing of our
  own is mocked; the database is real.
- The fakes serve `src/test/resources/fixtures/openai-recordings.json`, keyed
  by the exact input text, and fail on any text they have no recording for,
  naming it.
- A per-test switch makes the next call throw; it resets after each test.
- Deterministic mode (opt-in per test) returns stable hash-based vectors and
  canned enrichment. Use it only for tests about validation, limits and
  failure paths, and for keyword-search tests that need text the corpus
  lacks (the keyword leg reads only the stored text and the canned
  enrichment, never a vector). Search tests that do not test the semantic
  leg (client search, keyword search) also use it for the search request:
  every search embeds q, and a hash-based query vector scores about 0
  against any recorded chunk, so the semantic leg adds nothing. Semantic
  and hybrid ranking tests always use recordings, with one exception:
  tests of a candidate count or a grouping rule (how many nearest
  documents a leg keeps, which chunks a document contributes) plant
  vectors: `FakeOpenAi.near(query, other, weight)`, whose weight sets a
  known similarity order, or the query's own `FakeOpenAi.vectorFor` on
  the one document that must be nearest. Recorded vectors cannot place 25 documents
  just inside a limit; these tests check the limit, never relevance.
- Tests set `spring.ai.openai.api-key=test`, so the gateways reach the fakes.
- The corpus is `src/test/resources/fixtures/corpus.json`, shared with
  `scripts/seed.sh` and `scripts/e2e.sh`.
- Only the human runs `./gradlew recordFixtures`: it needs a real key and
  costs money. Re-record after any change to chunking, the enrichment prompt,
  a model, or a corpus document. After adding only a query, run
  `./gradlew recordFixtures -PmissingOnly`: it keeps every recorded answer and
  records only the texts that have none, because a full run re-enriches every
  document and the model's answers differ from run to run.

## Good tests

- Names say the behaviour and the condition, for example
  `returns409WhenEmailDiffersOnlyInLetterCase`.
- Every limit is tested on both sides: limit - 1, limit, limit + 1.
- Assert outcomes, not calls. Two exceptions: "no model call" where the
  request flow requires it (before the content-length 400 and the 404, and
  without a key), because not calling OpenAI is the requirement; and the
  prompt `EnrichmentGatewayTest` sees, because the prompt is the gateway's
  contract with the model and its outcome is only visible in a recording.
- Configuration defaults are tested through behaviour where a request can
  show them (a request at the default content limit). The one pin left,
  `SearchHybridTest.bindsTheSearchDefaults`, stays because without it a
  mutation run showed four defaults no request distinguishes (vector
  candidates, chunk scan, RRF k, the query embedding budget) changing
  with every test green. Since T13 a chunk scan of 50 fails another test
  too; a small step, such as 499, still fails only the pin.
- No redundant tests: each one must be able to catch a defect the others
  miss.

## Coverage and qa-pilot

- `./gradlew check` writes the JaCoCo report to
  `build/reports/jacoco/test/html`. There is no threshold: read it for
  untested branches that matter.
- Before a feature is marked passing, run qa-pilot's audit of that feature's
  tests, fix gaps that could hide a real defect, and note ignored findings in
  the evidence.
