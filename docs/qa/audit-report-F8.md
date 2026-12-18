# Audit report: F8-semantic-search tests

> qa-pilot audit, 2026-12-18. Scope: `document/service/HybridRankingTest`,
> `search/SearchHybridTest`, `search/SearchWithoutKeyTest` (added during
> the audit), the new tests in `document/repository/DocumentRepositoryTest`,
> `fakeai/FixtureRecorderTest` and `fakeai/FakeOpenAiTest`, and the changed
> search helpers in `SearchClientsTest` and `SearchDocumentsTest`. Checked
> against `docs/qa/test-plans/F8-semantic-search.md` and the code. Lenses:
> false-green and requirement gaps; flakiness, conventions and simplicity.

## Baseline

The suite passed with 203 tests. A first mutation run of 20 mutations left
3 uncaught: ranks counted from 0, the snippet always taken from the
headline, and keyword candidates cut to the document limit.

## Findings (verified against the code)

### Important

1. **The H1 snippet check could not tell a chunk from a headline.** The
   bill's text contains neither query word, so `ts_headline` returns the
   start of the content, which passed the same `contains`. Mutation
   `snippet-headline-always` survived. **Fixed:** the bill's and the bank
   statement's snippets must equal their stored content chunks.
2. **The e2e "address proof" step did not check the semantic leg** (the
   bill's tags match by keyword), **and it would fail at random on a
   long-lived database** (every run adds the same bill, and earlier bills
   tie with it). **Fixed:** the step requires the first document to be an
   electricity bill whose `matched_by` starts with `semantic`. It no longer
   depends on this run's id.
3. **Nearest-chunk results depended on dead index entries and on the
   plan.** `TestDatabase.empty` used DELETE, which leaves dead HNSW entries
   from earlier tests. **Fixed:** TRUNCATE; the candidate test forces the
   index path with `enable_seqscan = off`.
4. **Keyword candidates beyond the document limit were untested.**
   (mutation `keyword-candidates-20`). **Fixed:** a limit test with 25
   documents tied by keyword, the 25th holding the query's vector.
5. **Ranks counted from 0 went unnoticed** (mutation `rank-from-0`).
   **Fixed:** `countsRanksFromOne`, with k = 1.

### Worth fixing

6. **No search ran without a key** (plan H6). **Fixed:**
   `SearchWithoutKeyTest` asserts the header, keyword hits, no model call
   and no warning.
7. **The deterministic search helpers did not prove the query was
   embedded.** **Fixed:** they assert that `X-Search-Mode` is absent.
8. **The fake's hint asked for a full re-record.** **Fixed:** it names
   `-PmissingOnly`.
9. **e2e named the removed `searchByKeyword`.** **Fixed.**
10. **Two SearchHybridTest tests posted the corpus for nothing.**
    **Fixed:** only the tests that search the corpus add it.
11. **`FoundDocument` was copied field by field.** **Fixed:**
    `FoundDocument.toMatch`.

## Dropped

- Returning a half-filled `DocumentMatch` from the repository instead of
  `FoundDocument`: an object that is wrong until the service patches it is
  worse than one explicit conversion.

## Found on the way

- The pgvector in `pgvector/pgvector:pg17` is 1.0.0, with
  `hnsw.iterative_scan = strict_order` by default. An index scan then
  returns all 50 rows even with `ef_search` at 40 (checked on a temporary
  table: 50 rows; 40 with iterative scans off). Setting `ef_search` to 100
  still widens the search and is still tested, but the reason given in
  DECISIONS.md "Chunked embeddings" no longer held. The human approved the
  new reason, and the image is pinned to `pgvector/pgvector:1.0.0-pg17`.

## Healthy

- The pure ranking logic is in one class with 18 unit tests; every
  mutation of it is caught.
- A missing recording now fails the test instead of passing as an outage.
- The calibration table in DECISIONS.md comes straight from the
  recordings.
