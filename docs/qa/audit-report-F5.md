# Audit report: F5-add-document tests

> qa-pilot audit, 2026-12-18. Scope: `document/AddDocumentTest`,
> `AddDocumentLimitTest`, `AddDocumentWithoutKeyTest`,
> `document/repository/DocumentRepositoryTest`, the F5 unit test of
> `DocumentProperties`, `TestDatabase`, and the F5 changes to `FakeOpenAi` and
> `FakeOpenAiTest`; checked against `docs/qa/test-plans/F5-add-document.md`.
> Four lenses in parallel: false-green, flakiness, duplication and complexity,
> conventions and structure.

## Baseline

`./gradlew check` passed with 146 tests before the audit. A mutation check
of 24 mutations had already run, and every mutation was caught.

## Findings (verified against the code)

### Important

1. **D2 did not check which slice each chunk holds.** The expected embedded
   text was built from the stored chunk content. A service that stored
   chunk 0 and its vector for every content chunk passed, and so would have
   lost the second half of the review. **Fixed:** the first chunk must start
   the content, the second must end it, and the two must differ. Mutation
   `same-chunk-everywhere` proves the check.
2. **The enrichment log check could pass on another test's log line.**
   `CapturedOutput` also holds the class-level capture. A line from the
   embedding test contains "Electricity bill", so the two separate
   `contains` checks could match across tests, depending on test order.
   **Fixed:** the test now checks the exact line
   `Enrichment failed for "Electricity bill"`.

### Worth fixing

3. **The type's weight was checked in deterministic mode**, on a successful
   indexing path, which TESTING.md does not allow. **Fixed:** the test now
   uses the recorded bill, where "electr" must have four weight-A positions
   (title, summary, type, tag); without the type it has three. The canned
   enrichment's type is back to `test document`. The `FakeOpenAi` javadoc now
   uses TESTING.md's wording.
4. **L1 bound an empty source**, so a value set in configuration went
   unnoticed. **Fixed:** the test reads `DocumentProperties` from the
   app context in `AddDocumentTest`. The unit test is removed.
5. **D5 checked only the status.** **Fixed:** it also checks that the
   detail names 51 and 50.
6. **D10 did not check that the cause is logged.** **Fixed:** it checks for
   `Embedding failed for "Electricity bill March"` and the cause.
7. **Model-call assertions went past the documented exception.** **Fixed:**
   D6 and D7 no longer assert calls, because a 400 from Spring MVC never
   reaches the service. TESTING.md now names every place where the request
   flow requires "no model call": the length 400, the 404 and a missing key.
8. **D6b duplicated `CreateClientTest.returns400WhenTheBodyIsNotJson`**,
   which already covers the same handler. **Removed.**
9. Small fixes: the emoji test is renamed to
   `returns201WhenTheContentIs50EmojiAtALimitOf50`; D1 queries the chunks
   once; `TestDatabase.count` replaces four copies of the count query;
   `DocumentRepositoryTest` explains why it keeps `@AutoConfigureMockMvc`
   (to reuse the cached context).

## Dropped

- "Drop the row checks that repeat the response": TESTING.md requires
  integration tests to check the database rows as well as the body.
- "Write the `NewDocument` constructor once with a ternary per field": the
  two-branch form is no longer, and it is clearer.

## Healthy

- Each integration context empties the database before it acts. The fake
  is reset after every test, including parameterized ones. Tests do not run
  in parallel.
- Vector equality is exact: pgvector and `Float.toString` both print the
  shortest decimal that reads back as the same float.
- F5 adds one context (limit 50). The no-key test and the repository test
  reuse cached contexts.
