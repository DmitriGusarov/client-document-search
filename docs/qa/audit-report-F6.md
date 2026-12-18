# Audit report: F6-client-search tests

> qa-pilot audit, 2026-12-18. Scope: `search/SearchClientsTest` and
> `client/service/ClientSearchServiceTest`, checked against
> `docs/qa/test-plans/F6-client-search.md` and the code in `client` and
> `search`. Lenses: false-green and requirement gaps; flakiness and
> conventions; simplicity.

## Baseline

`./gradlew check` passed before the audit. A mutation check of 16
mutations had already run, and every mutation was caught.

## Findings (verified against the code)

### Critical

1. **No query matched a client by first or last name alone.** Every
   positive query also matched the email or the description. Removing
   `first_name` or `last_name` from the search would have left every test
   green, so "Doe" could have returned nothing in production. **Fixed:**
   "bob" finds Bob Brown (email x1@...) with `["first_name"]`, and "smyth"
   finds Anna Smyth with `["last_name"]`. Both queries are lower case, so
   they also cover case-insensitivity on names. Mutations `first-name-off`
   and `last-name-off` prove the checks.

### Important

2. **`last_name` in `matched_fields` was never asserted.** Fixed by
   finding 1. Mutation `last-name-label` proves it.
3. **`matched_fields` was not checked for a query of more than one
   word.** **Fixed:** "John NevisWealth" must give `["first_name",
   "email"]`. Mutation `matched-needs-every-word` proves it.
4. **The id tie-break was caught only by chance.** Ids were random, so
   insertion order matched id order in about half of the runs. **Fixed:**
   the tied pair gets fixed ids, and the larger one is inserted first.

### Worth fixing

5. **The cap was tested at 10 and 11 but not at 9.** TESTING.md asks for
   both sides of every limit. **Fixed:** one parameterized test now runs
   9, 10 and 11.
6. **The 400 bodies were not checked.** **Fixed:** the test now asserts
   `$.status`, as `CreateClientTest` does.
7. **The SQL repeated the match rule eight times**, once for the filter
   and once for `matched_fields` per field. **Fixed:** a `LATERAL`
   subquery compares each field with each word once. `ESCAPE` stays,
   because DECISIONS.md asks for it to be explicit.
8. **Duplicates removed:** the "NEVISWEALTH" check (the lower-case email
   already proves case-insensitivity), the single-word split test, and
   the single-use `ClientHit.of` factory.

## Dropped

- **"Unicode whitespace such as U+2003 passes `@NotBlank` and returns
  every client":** a test showed that `@NotBlank` rejects it. The value
  stays among the 400 cases as a guard.
- **"The ten-row cap test is redundant":** the feature notes and
  TESTING.md ask for every side of the limit. The case now runs inside
  the parameterized test.
- **"The expected order is recomputed with a comparator":** the tied pair
  is ordered by id, so the expected list must be computed. The comparator
  states the rule in three lines.

## Healthy

- Collation and uuid ordering agree between Postgres and Java for the
  test data.
- Every database test class empties the database first.
- The layer rules hold: search reaches client only through
  `ClientSearchService`.
