# Test Plan: F2-access-key
> Source: `feature_list.json` (F2 notes), `DECISIONS.md` ("Demo is served over plain HTTP",
> "External embedding API (OpenAI)"), `ARCHITECTURE.md` ("Errors", "Running without an OpenAI
> key", "Configuration", "Hot spots") · Depth: thorough for the filter (authentication),
> standard for the rest · 2026-12-17

## Assumptions

- Exempt paths: `/actuator/health` and `/actuator/health/**`, `/swagger-ui.html` and
  `/swagger-ui/**`, `/v3/api-docs` and `/v3/api-docs/**`. Every other path, existing
  or not, needs the key.
- A key that is empty after trimming counts as not configured; the filter then lets
  everything through.
- The `demo` check reads `spring.ai.openai.api-key`; blank and `not-set` both count as
  missing (`ARCHITECTURE.md`, "Running without an OpenAI key").

## Scenarios

| ID | Scenario | Priority | Level | Catches |
| --- | --- | --- | --- | --- |
| S1 | Key configured, no header → 401 `application/problem+json`, `status` 401, no row written, body does not contain the key | P1 | integration (MockMvc) | filter missing; key leaked in the error |
| S2 | Key configured, header value wrong, one character short, with a trailing space, in another letter case, or empty → 401 | P1 | integration | `startsWith`, `trim`, `equalsIgnoreCase`, any value accepted |
| S3 | Right key → `POST /clients` 201; header name in lower case (`x-api-key`) over real Tomcat → 201 | P1 | integration (lower case: real Tomcat) | filter blocks valid requests; header name compared exactly |
| S4 | No key sent: `/actuator/health`, `/actuator/health/liveness`, `/v3/api-docs`, `/swagger-ui/index.html` → 200 | P1 | integration | exemptions broken or exact-match only |
| S4b | No key sent: `/swagger-ui.html` redirects into `/swagger-ui/` (not 401) | P2 | integration | the shortcut reviewers open is blocked |
| S5 | No key sent: `/actuator/healthx`, `/actuator/info`, an unknown path → 401 | P1 | integration | prefix without `/`, exemption too wide, 404 leaks paths |
| S6 | No key sent over real HTTP: `POST /swagger-ui/../clients` and `/actuator/health/../../clients` with a valid body → 401, no row | P1 | integration, real Tomcat | exemption checked on the raw URI (bypass) |
| S7 | Right key over real HTTP with malformed JSON → 400 `ProblemDetail` | P2 | integration, real Tomcat | filter breaks error handling |
| S8 | No key configured → `POST /clients` without header → 201 | P1 | existing `CreateClientTest` | filter on when it should be off |
| S9 | Blank key configured (`""`, `"   "`) → a request without header passes the filter | P1 | unit (`AccessKeyFilterBlankKeyTest`) | blank env value from compose locks every request |
| S10 | (`OpenApiDocsTest`) `/v3/api-docs` declares `components.securitySchemes.apiKey` (`apiKey`, `header`, `X-API-Key`) and a global `security` requirement on it | P2 | integration | no Authorize button in Swagger UI |
| S11 | `demo`, access key missing or blank → fails; the message names `app.security.access-key` | P1 | `ApplicationContextRunner` | public demo without protection |
| S12 | `demo`, access key set, OpenAI key missing, blank or `not-set` → fails; the message names the OpenAI key | P1 | `ApplicationContextRunner` | demo without a working model |
| S13 | `demo`, both keys set → starts | P1 | `ApplicationContextRunner` | check too strict |
| S14 | no `demo` profile, no keys → starts | P1 | `ApplicationContextRunner` | check runs outside `demo` |
| S15 | the real application under `demo` with both keys starts and holds a `DemoStartupCheck` bean | P1 | integration (`DemoProfileWiringTest`) | check not scanned, so the demo starts open |

## Out of scope

- Constant-time comparison (`MessageDigest.isEqual`): not observable in a test;
  checked on review.
- Brute-force or rate limiting: not required; the demo key is rotated after the review.
- A key that is whitespace only: treated as blank by the same check as S9.

## Automation notes

- S1-S7 and S10 share one context: `@SpringBootTest(webEnvironment = RANDOM_PORT)` with
  a key and `@AutoConfigureMockMvc`; S6-S7 use the JDK `HttpClient` against the port.
- S9 is a unit test; S10 shares `CreateClientTest`'s context; S11-S14 need no database;
  S15 needs its own context (`demo` profile).
- The Gradle `test` task removes `APP_SECURITY_ACCESS_KEY` and `SPRING_PROFILES_ACTIVE`,
  so an exported `.env` cannot change test results.
- Not test-first, verified by running: compose passes `APP_SECURITY_ACCESS_KEY` and
  `SPRING_PROFILES_ACTIVE`; `.env.example`; `e2e.sh` also checks that a request without
  the key gets 401 when a key is given. Run: `APP_SECURITY_ACCESS_KEY=local-test-key
  docker compose up --build -d`, `./scripts/e2e.sh http://localhost:8080 local-test-key`,
  `curl` without the key (401), `curl --path-as-is` on `/swagger-ui/../clients` (401).
