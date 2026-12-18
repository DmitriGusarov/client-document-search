# Audit report: F7-keyword-document-search tests

> qa-pilot audit, 2026-12-18. Scope: `search/SearchDocumentsTest`, against
> `docs/qa/test-plans/F7-keyword-document-search.md` and the code in
> `document` and `search`. Lenses: false-green and requirement gaps;
> flakiness, conventions and simplicity.

## Baseline

The tests passed, and 11 mutations had been run, all caught.

## Findings (verified against the code)

### Important

1. **The ranking test could not catch the defect in its name.** For
   "statement", the recorded bank statement matches in its title, summary,
   type and content, while the investment review matches once in its
   content. The test passed with every weight equal, and also with rank
   dropped from the ordering whenever the random ids happened to sort
   correctly. Both reviewers found this. **Fixed:** deterministic
   documents in which the word occurs once each, either in the title or
   in the content. The content-only documents are added until one has a
   smaller id. A second test checks frequency: two occurrences beat one
   in the same field. Mutations `equal-weights` and `id-only` prove it.

### Worth fixing

2. **No hit had a null summary or type.** **Fixed:** with enrichment
   failing, the hit keeps both keys as JSON null. A `NON_NULL` mutation
   proves it.
3. **The snippet test used deterministic mode, but neither TESTING.md
   nor the plan allowed it.** **Fixed:** TESTING.md now allows it for
   keyword tests that need text the corpus lacks; the keyword leg never
   reads a vector. Scenarios K4b, K7 and K8 were added to the plan.
4. **The corpus was posted and then deleted in 4 of 10 runs.** **Fixed:**
   only the tests that read the corpus add it.
5. **"the" and "%" both give an empty tsquery.** **Fixed:** "%" dropped.

## Dropped

- Telling `ts_rank` from `ts_rank_cd`: the difference is word proximity.
  No requirement depends on it, so it is not a test target.

## Healthy

- Equal tsv gives exactly equal ranks, so the id order of the cap test is
  stable. Java's string order of UUIDs matches Postgres's uuid order.
- The e2e invoice number is unique to each run.
- `ts_headline` runs only on the returned rows.
