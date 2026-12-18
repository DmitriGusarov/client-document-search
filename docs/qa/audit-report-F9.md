# Audit report: F9-docs-and-demo

> qa-pilot audit, 2026-12-18. Scope: `README.md` (accuracy against the code
> and completeness against the F9 notes and the brief), the OpenAPI tests in
> `common/OpenApiDocsTest`, the OpenAPI configuration and annotations, and
> `scripts/seed.sh`. Checked against `docs/qa/test-plans/F9-docs-and-demo.md`.

## Baseline

`./gradlew check` passed with 215 tests. The README's curl commands ran as
written against a seeded local stack.

## Findings (verified against the code)

### Important

1. **Prerequisites listed only Docker.** `init.sh` needs a JDK 17+ to start
   Gradle, and `seed.sh` needs python3. **Fixed** in "Run it".
2. **The README did not say seed.sh and e2e.sh need an OpenAI key.**
   Without one, both stop at the first document (503). **Fixed.**

### Worth fixing

3. **The request examples were only checked to exist.** A renamed field
   would have left Swagger's "Try it out" sending a body the API rejects.
   **Fixed:** the test posts both examples and expects 201. Mutation
   `example-camel-case` proves it.
4. **The Problem schema lacked `type` and `instance`.** **Fixed:** both
   added, and a test compares the keys of real 400, 404 and 409 bodies
   (including malformed JSON) with the schema.
5. **The 400 for `POST /clients` did not mention malformed JSON**, which
   has no `errors`. **Fixed.**
6. **seed.sh crashed with a traceback** when the app was unreachable or
   answered with something other than JSON, and blamed every document
   failure on the OpenAI key. **Fixed:** network errors fail like the
   others, the reason depends on the status, and the remaining documents
   are counted by position.
7. **README wording:** "every request needs X-API-Key" (Swagger UI, docs
   and health are open); "503 when OpenAI failed" (only the embedding
   call; failed enrichment still stores the document); "the best chunk is
   the snippet" (the best *content* chunk); "matched by keyword only through
   the tag" (also "addressed" in a summary); "each feature was audited"
   (each feature with code). **All fixed.**

## Dropped

- None.

## Healthy

- Every limit, status code, model name and threshold number in the README
  matches the code.
- No secret in the README, the working tree or the git history; `.env` was
  never tracked.
- The 401 customizer touches only documented API paths: actuator endpoints
  are not in the OpenAPI document.
