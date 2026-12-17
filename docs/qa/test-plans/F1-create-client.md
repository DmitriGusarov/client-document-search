# Test Plan: F1-create-client
> Source: `feature_list.json` (F1 notes), `ARCHITECTURE.md` ("Errors", "`POST /clients`",
> "Data model"), `DECISIONS.md` ("API surface limited to the brief") · Depth: standard,
> fixed by the feature's "Test first" list rather than asked separately · 2026-12-17

## Assumptions

- A 400 body lists the invalid fields under `errors`, each with its snake_case
  name (`first_name`, `social_links[0]`). The brief and `ARCHITECTURE.md` only
  require a `ProblemDetail`; field names make the 400 testable for the right reason.
- `description` sent as missing or `null` is returned as `null`.

## Scenarios

All integration (`@SpringBootTest`, MockMvc, Testcontainers), class `CreateClientTest`.
Each asserts the status, the body and the `clients` rows. Data: inline JSON; the
table is emptied before each test.

| ID | Scenario | Priority | Catches |
| --- | --- | --- | --- |
| S1 | All fields (`Zoë`, `O'Brien`, `John.Doe@NevisWealth.com`, description, one link) → 201, UUID `id`, every field echoed in snake_case with the email in the case sent, no `Location` header; one row equal to the body, with the same `id` | P1 | lost field, wrong `id` returned, camelCase JSON, email normalized, encoding or string-built SQL |
| S2 | Required fields only, one-character names → 201 with `description: null`, `social_links: []`; row has `{}` | P1 | optional field required, null array stored, a too strict length check |
| S3 | `social_links: null` → 201 with `[]` | P1 | null passed through |
| S4 | 400 for each of `first_name` and `last_name`: missing, `""`, `"   "` | P1 | missing `@NotBlank`, `@NotEmpty` used instead |
| S5 | 400 for: no `email`; `email` `""`; `email` `"not-an-email"` | P1 | missing `@Email`, or `@Email` alone accepting `""` |
| S6 | 400 for `social_links` `[null]`, `[""]`, `["  "]`, field reported as `social_links[0]` | P1 | item constraint not applied |
| S7 | 400 for malformed JSON and for an empty body | P1 | 500 instead of 400 |
| S8 | Every 400 in S4-S7: `application/problem+json`, `status: 400`, the offending field in `errors` (S4-S6), and no row written | P1 | 400 for the wrong reason, partial write |
| S9 | Same email twice → second is 409 `ProblemDetail`; one row, unchanged | P1 | missing unique index, upsert |
| S10 | Same email in another letter case → 409; the stored email keeps the first request's case | P1 | index on `email` instead of `lower(email)`, overwrite |
| S11 | Two clients with the same names, different emails → both 201, two rows | P2 | unique constraint on the wrong column |

## Out of scope

- Other integrity errors not reported as 409: validation blocks every NOT NULL
  violation, so the API cannot raise one; guarded by catching only
  `DuplicateKeyException`, checked on review.
- Unknown JSON fields, wrong JSON types, wrong `Content-Type`: Spring MVC and
  Jackson defaults, no requirement.
- Concurrent duplicate inserts: the unique index decides, and S9/S10 exercise it.
- Access key (F2), OpenAPI annotations (F9).

## Automation notes

- Reuse `TestcontainersConfiguration`. Read rows with `JdbcClient` in the test.
- Not test-first, verified by running: Flyway `V1` (every test starts the
  context, which migrates); `scripts/e2e.sh` against `docker compose up --build -d`:
  create with a unique email (201), the same email upper-cased (409), an invalid
  email (400).
