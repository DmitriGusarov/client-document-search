# Audit report: F10-api-hardening tests

> qa-pilot audit, 2026-12-21. Scope: the tests added or changed for F10:
> the NUL and length-limit tests in `client/CreateClientTest`,
> `document/AddDocumentTest` and `search/SearchClientsTest`;
> `client/service/ClientServiceTest`, `common/UnexpectedErrorTest`; the
> budget tests in `ai/EmbeddingGatewayTest`, `search/SearchHybridTest` and
> `fakeai/FakeOpenAiTest`; the new stall switch in `fakeai/FakeOpenAi`.
> Checked against `docs/review/2026-12-21.md` (findings 1, 3, 7a, 10) and
> the code. Lenses: false-green; flakiness; simplicity, conventions and
> cost. Two review rounds.

## Baseline

The targeted classes passed (110 tests) and `./gradlew check` passed with
250 tests. A mutation run of 12 mutations, in two scratchpad copies, was
caught in full: NUL pattern accepting everything, catch-all handler
removed or leaking the message, any integrity error as 409 (the review's
`err-dup-any-integrity`), title 301, q 499, search without the budget, an
Error wrapped as an outage, the interrupt flag dropped, first name 101,
21 links, email 253.

## Findings (verified against the code)

### Important

1. **Nothing proved the stalled call is interrupted.** With
   `cancel(false)` every test still passed, and an outage would pile up
   abandoned calls. **Fixed:** `FakeOpenAi` records an interrupted stall
   (`awaitInterruptedStall`); the gateway and hybrid tests assert it.
   Mutation `cancel-without-interrupt` now fails both.
2. **`ClientServiceTest` started a seventh Spring context and Postgres
   container** (no `@AutoConfigureMockMvc`, so a different cache key).
   **Fixed:** the annotation, with a comment saying why.

### Worth-fixing (all fixed)

3. **The NUL row for `email` passed without `@NoNulCharacter`**, because
   `@Email` rejects NUL too. **Fixed:** the test also asserts the NUL
   message. Mutation `email-without-nonul` now fails it.
4. **The hybrid test's upper time bound (budget + 2 s) covered the whole
   request** and could trip on a slow runner. **Fixed:** between the
   budget and the stall minus the budget (2 s to 8 s), which is the claim.
5. **A redundant key test and two names that claimed timing they did not
   measure** in `EmbeddingGatewayTest`. **Fixed:** removed and renamed.
6. **The same 400 block twice in `AddDocumentTest`.** **Fixed:**
   `assertRejectedNaming`.

### Round 2 (Worth-fixing, both fixed)

7. **The NUL field check had become `containsOnly` for every row**, so a
   repeated error on a field other than email passed. **Fixed:** each row
   states its error count (2 for email, 1 otherwise).
8. **A 200 ms budget could expire before the stalled task started** on a
   busy machine, so no interrupt would be recorded. **Fixed:** the unit
   test's budget is 1 s.

### Dropped

None.

## What is healthy

- Every limit is tested at limit - 1, limit and limit + 1 with the stored
  row checked, and every rejection checks that nothing was written and,
  for documents, that no model was called.
- The catch-all 500 is tested without a Spring context (standalone MockMvc
  with the real advice), so it adds no container.
- The fake's stall sleeps outside its lock and ends on interrupt, so a
  stalled call cannot block or leak into the next test.
