# Audit report: F1-create-client tests
> qa-pilot:audit, 2026-12-17. Scope: `src/test/java/com/nevis/searchservice/client/CreateClientTest.java`
> and `TestcontainersConfiguration`, against `docs/qa/test-plans/F1-create-client.md` and
> `src/main/java/com/nevis/searchservice/{client,common}`. API only.

## Baseline

- `./gradlew check`: passing. `CreateClientTest`: 17 tests, 17 passed, 0 skipped.
- Mutation check before the audit: 9 mutations, 8 caught; catching any
  `DataAccessException` as 409 is not caught (unreachable through the API, out
  of scope in the plan).
- JaCoCo: 100% of instructions in the F1 classes.

## Findings

Four lenses (false-green, flakiness, simplicity and structure, conventions),
each verified against the code. All fixes are in `CreateClientTest.java` and
`src/test/resources/config/application.properties`.

### Important

1. **No shared test key, so integration tests do not share a context.**
   `CreateClientTest` was a bare `@SpringBootTest` running on the `not-set`
   default, against `docs/TESTING.md` ("tests set `spring.ai.openai.api-key=test`"),
   and every later test class copied from it would start its own context and
   container. Fixed: `src/test/resources/config/application.properties` sets the
   key for every test context. The startup tests keep their own contexts on
   purpose, since they test other keys. The lens's suggested fix (`not-set` in
   `CreateClientTest`) was rejected because it contradicts `docs/TESTING.md`.

### Worth-fixing (all fixed)

2. **Returned `id` not compared with the stored row.** A random id in the
   response would pass. Fixed: `Row` reads `id`, and S1 compares it with `$.id`.
   Proven: returning `UUID.randomUUID()` fails S1.
3. **Blank `first_name` and missing `last_name` untested.** `@NotEmpty` on
   `first_name` would pass. Fixed: three cases added. Proven: that mutation
   fails the `first_name: "   "` case.
4. **Malformed-body 400s did not check the cause.** Fixed: `detail` must be
   "Failed to read request".
5. **Pipe-delimited `@ValueSource` with `split`.** Fixed: `@MethodSource` with
   `name = "{0}: {1}"`, so a failure names the field and the body.
6. **409 in another letter case did not check the first name.** Fixed: the
   second request sends another first name; the row keeps "A" and the email's
   first case.

### Dropped

- "S9 (same-case duplicate) is covered by S10": kept on purpose, because the
  F1 "Test first" list in `feature_list.json` requires a same-case 409.
- Flakiness lens: no findings.

## After the fixes

- `CreateClientTest`: 20 tests, all passing; `./gradlew check` passing.
- Mutation total: 11 mutations, 10 caught; the uncaught one is out of scope
  (see the plan).

## What's healthy

- Every test asserts status, body and rows, and every 400 and 409 asserts that
  nothing was written or overwritten.
- No mocks: the database is real, and outcomes are asserted, not calls.
- Each test is tied to a named defect in the plan, and the mutations confirm it.
