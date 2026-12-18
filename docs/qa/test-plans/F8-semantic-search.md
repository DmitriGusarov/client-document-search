# Test Plan: F8-semantic-search
> Source: `feature_list.json` F8; DECISIONS.md "Hybrid document search in
> the first submission", "Chunked embeddings", "`/search` returns one typed
> list", "Tests use recorded model outputs", F7 entry; ARCHITECTURE.md
> `GET /search?q=` steps 3-6, "Configuration", "Tests". Depth: standard.
> Date: 2026-12-18.

## Behaviour

`GET /search?q=` embeds `q` and, in one read-only repository transaction
that sets `hnsw.ef_search` to 100 with `set_config`, takes the 50 nearest
chunks. A document's semantic score is its best chunk of either kind, and it
is a semantic hit when that score reaches the similarity threshold. The
keyword leg (F7) now returns its top 50. Reciprocal Rank Fusion (k = 60,
ranks from 1, ties by id) merges the two ranked lists into the top 20;
`matched_by` lists `semantic` and/or `keyword` in that order. Snippet: a
keyword-only hit gets the `ts_headline` excerpt; a semantic hit gets the
content of its best `content` chunk among the 50 candidates, even one below
the threshold, or the headline when it has none. If `q` cannot be embedded,
the semantic leg is skipped, the results are the keyword leg's, and the
response carries `X-Search-Mode: keyword-only`, declared on the controller
for springdoc.

## Assumptions

- The threshold is calibrated on the recorded query-to-chunk similarities.
  The default of 0.30 is too high: "address proof" scores 0.279 against the
  bill (its profile chunk). The value and the scores behind it go in
  DECISIONS.md.
- "An unrelated query" needs a recording: "chocolate cake recipe" and "ski
  holiday weather forecast" are added to the corpus, and the human records
  them with `./gradlew recordFixtures -PmissingOnly`. That mode keeps every
  recorded answer; a full run re-enriches the corpus, and the new answers
  would invalidate the F5-F7 expectations.
- A missing recording now throws `AssertionError`, not
  `IllegalStateException`. The gateways turn a RuntimeException into an
  outage, which search answers with keyword-only results, so a stale
  recording would otherwise pass silently.
- F7's keyword tests search texts with no recording ("INV-2024-0117",
  "zeppelin"). They switch the fakes to deterministic mode just before the
  search: a hash-based query vector scores about 0 ± 0.03 against any
  recorded chunk, far below the threshold, so the semantic leg adds nothing
  and the tests keep testing the keyword leg. TESTING.md allows this for
  keyword tests that need text the recordings lack.
- No header in hybrid mode: DECISIONS.md names only `keyword-only`.
- A missing key (`OpenAiKeyNotSetException`) falls back without a log line,
  because startup already warns; any other embedding failure logs a warning.

## Scenarios

| ID | Scenario | Priority | Level | Defect it catches |
| --- | --- | --- | --- | --- |
| R1 | a document in both lists ranks above documents in one list, even above one ranked first in its list | P1 | unit | fusion keeps one list's order, or sums scores wrongly |
| R2 | one list empty: the order is the other list's | P1 | unit | crash or reorder on an empty leg |
| R3 | equal fused scores (first in one list each) are ordered by id | P1 | unit | unstable order |
| R4 | 19, 20, 21 fused documents give 19, 20, 20 | P1 | unit | cap missing or off by one |
| R5 | k changes the result: a document ranked 1 in one list against one ranked 4 in both; with k = 1 the first wins (1/2 > 2/5), with k = 60 the second (1/61 < 2/64) | P2 | unit | k ignored or hard-coded |
| R6 | `matched_by` is `[semantic, keyword]`, `[semantic]` or `[keyword]` | P1 | unit | wrong or unordered legs |
| R7 | a document's semantic score is its best chunk of either kind; a document whose best chunk is under the threshold is not a semantic hit, one exactly at it is | P1 | unit | worst or first chunk used; threshold off by one side |
| S1 | keyword-only hit gets the headline, even with a content chunk among the candidates | P1 | unit | semantic snippet leaking into keyword-only hits |
| S2 | semantic hit gets its best content chunk, even one under the threshold, and not the profile chunk that made it a hit | P1 | unit | snippet from tags, or no snippet below the threshold |
| S3 | semantic hit with only its profile chunk among the candidates gets the headline | P1 | unit | profile text shown as the snippet |
| H1 | recorded: "address proof" returns exactly the bill (`[semantic, keyword]`) then the bank statement (`[semantic]`), the bill's snippet from its text, not its tags; no `X-Search-Mode` | P1 | integration | the brief's example broken; the semantic leg missing; the threshold moved past either edge |
| H3 | recorded: "chocolate cake recipe" and "ski holiday weather forecast" return no documents | P1 | integration | threshold too low or not applied |
| H4 | inside a transaction around the service's search, `SHOW hnsw.ef_search` is 100; on the same connection (same `pg_backend_pid`) afterwards it is 40 | P1 | integration | ef_search not set, or set for the session |
| H5 | embedding switch: "address proof" returns the keyword leg's results with `X-Search-Mode: keyword-only` and a warning log line | P1 | integration | 500 or 503 instead of the fallback |
| H6 | no key (`not-set`): keyword results with the header, no warning | P2 | integration | the fallback missing when no key is set |
| H7 | repository: 51 chunks give the 50 nearest, nearest first with similarity 1.0 for the query's own vector; 51 keyword matches give 50 ids | P2 | integration | candidate counts not applied; similarity computed as distance |
| L1 | the context binds every `app.search` default (`vector-candidates` 50, `keyword-candidates` 50, `ef-search` 100, `rrf-k` 60, `similarity-threshold` as calibrated) | P2 | integration | a wrong default |
| O1 | `/v3/api-docs` declares the `X-Search-Mode` header on `/search` | P2 | integration | header undocumented |

## Not test-first, verified by running

- The calibration (a script over the recordings, output in DECISIONS.md).
- `scripts/e2e.sh` searches "address proof" and expects the bill it added
  (live OpenAI).

## Plan review (qa-pilot, 2026-12-18)

Accepted: every existing `/search` test now needs a query vector (client
and F7 tests use deterministic mode for the search, see Assumptions); the
threshold window is measured after recording, not assumed: unrelated
queries reach 0.221, the bill 0.279, threshold 0.25 (DECISIONS.md, F8);
H1 pins the exact semantic set; H7 moved to the repository level instead
of being dropped; H4 compares the backend pid so both checks use one
connection. H2 removed: the passport's tags match "identity document" by
keyword, so it could not show a semantic-only hit; H1's bank statement
does. Rejected: "NevisWealth" as a no-document case (the review itself
found the investment review contains the word).

## Audit (qa-pilot audit, 2026-12-18)

Report: `docs/qa/audit-report-F8.md`. Added: snippets equal to the stored
chunks (H1), `countsRanksFromOne`, the keyword-candidates limit test, the
no-key search (H6) in `SearchWithoutKeyTest`, no-header checks in the
deterministic helpers, and an e2e step that requires a semantic match.
H7 runs through the HNSW index; it no longer stands for ef_search, which
pgvector 1.0's iterative scans make irrelevant to the row count. H4 covers
ef_search.
