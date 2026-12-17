# Refactoring plan: F1-create-client tests
> From `docs/qa/audit-report.md`, 2026-12-17.

All steps were small and are done in the F1 session; nothing is left open.

1. Done (S): shared test key in `src/test/resources/config/application.properties`.
   Verify: `./gradlew test`, all classes pass.
2. Done (S): compare the stored `id` with the response; add blank `first_name`
   and missing `last_name`; check the cause of malformed-body 400s; name
   parameterized cases; check the first name in the case-insensitive 409.
   Verify: `./gradlew test --tests '*CreateClientTest'` (20 pass), and the
   random-id and `@NotEmpty` mutations each fail a test.
