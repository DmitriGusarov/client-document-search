# Audit report: F11-search-quality tests

> qa-pilot audit, 2026-12-21. Scope: the tests added or changed for F11
> (review findings 2, 4, 5 and 6): the ranking and paging tests in
> `search/SearchClientsTest`, the word-start pattern test in
> `client/service/ClientSearchServiceTest`, the `nearestChunks` tests in
> `document/repository/DocumentRepositoryTest`,
> `fusesSemanticCandidatesBeyondTheDocumentLimit` in
> `search/SearchHybridTest`, `FakeOpenAi.near`, and the client and
> address-proof steps of `scripts/e2e.sh`. Lenses: false-green and
> correctness; flakiness, simplicity and conventions. One review round,
> then a red run and a mutation for each fix.

## Baseline

`./gradlew check` passed before the audit. JaCoCo shows every line and
branch of `ClientRepository`, `ClientSearchService`, `SearchService`,
`SearchController` and `DocumentRepository` covered. 16 mutations in two
scratchpad copies were all caught: each match tier changed, sum replaced
by max, order without the score, offset ignored, total capped at the page,
`next <= total`, documents on every page, `@Max` raised, no regex escape,
word start anywhere, no grouping by document, chunk scan equal to the
document count, no nearest content chunk, every chunk of a document, 20
semantic candidates.

On a compose stack (port 18080): `e2e.sh` passed all steps; `EXPLAIN`
of the new semantic query shows `Index Scan using
document_chunks_embedding_idx` under the grouping; 12 clients paged as
10 + 2 with `X-Total-Clients: 12` and one `Link`; `client_offset=1001`
gave 400.

## Findings (verified against the code)

### Important

1. **The `Link` header kept `+` in q unencoded.** `queryParam("q", q)`
   with `encode()` escapes only characters illegal in a query, so `c++`
   went out as `q=c++%20...`, which a server reads as `c  ...`. Confirmed
   on the stack. MockMvc does not decode `+` as a space, so following
   the link in a test could not show it. **Fixed:** q is a URI variable
   (`buildAndExpand`); the test asserts the whole header
   (`q=c%2B%2B%20x%26y`) and follows it. Red before the fix.

### Worth fixing

2. **`Link` could point past the largest accepted offset.** With 1,011
   or more matches, offset 1000 offered `client_offset=1010`, which
   returns 400. **Fixed:** no next page past `MAX_CLIENT_OFFSET`; a test
   with 1,011 clients at offsets 990 and 1000. Red before the fix.
3. **The regex-character test caught a missing escape only for invalid
   expressions.** Filtering is ILIKE, so `[x]`, `a.b` and `\d` passed
   unescaped. **Fixed:** the test ranks a word start against a decoy that
   matches the unescaped expression; the no-escape mutation now fails it
   (previously only the unit test caught it).
4. **Offset 1000 was checked for status only.** **Fixed:** the test
   asserts the empty page, `X-Total-Clients` and no `Link`.
5. **Planted vectors were not in `docs/TESTING.md`.** It said ranking
   tests always use recordings. **Fixed:** the exception for candidate
   count and grouping tests, with `FakeOpenAi.near`, is written down.
6. **Duplicated helpers** in `SearchClientsTest` (two `search` bodies,
   `ids` and `types`). **Fixed:** one request helper and one JSON list
   helper. The two insert helpers in `DocumentRepositoryTest` stay
   separate: the keyword tests need the document's own content.

### Dropped

- "A changed corpus needs a full re-recording": the new corpus document
  is an addition, and recordings are keyed by text, so
  `recordFixtures -PmissingOnly` records it. The corpus change and its
  test (finding 11a) wait for that recording and are not in this audit.
- HNSW nondeterminism: the tests use at most 61 rows against
  `ef_search` 100 with iterative scans, and the planted similarity gaps
  (0.97 against 0.71) are far above the cross-term noise.
- No new Spring context; NULL descriptions; case-insensitive exact
  match; both ordering tests discriminate (by name and by max they give
  another order).

## What's healthy

The ordering tests are built so the expected order differs from name,
insertion and max-score order. Paging is tested on both sides of every
boundary (19, 20, 21 matches; offsets 0, 10, 20, 21). The limit tests
plant vectors with a known order instead of relying on hash vectors.
