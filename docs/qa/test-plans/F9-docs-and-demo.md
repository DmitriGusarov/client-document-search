# Test Plan: F9-docs-and-demo
> Source: `feature_list.json` F9; `docs/brief.pdf` "Deliverables";
> DECISIONS.md "Full harness-rules process" (the README leads with the API
> and the brief's examples), "`/search` returns one typed list", "External
> embedding API (OpenAI)" (production path), "Demo is served over plain
> HTTP"; ARCHITECTURE.md "Errors", "Running without an OpenAI key".
> Depth: standard. Date: 2026-12-18.

## Behaviour

A reviewer can understand, run and try the service from three places: the
README, Swagger UI (`/swagger-ui.html`, from `/v3/api-docs`) and the seeded
demo. The OpenAPI document describes the JSON the API really speaks
(snake_case), every operation's error responses as ProblemDetail, and
examples for the requests and for both brief searches. `scripts/seed.sh
<base-url> [access-key]` posts the corpus clients and documents through the
API.

## Assumptions

- The OpenAPI document is generated (springdoc), so its correctness is
  tested; the README is prose, checked by running every command it shows.
- springdoc reads models through swagger-core's own Jackson 2 mapper, which
  does not see `spring.jackson.property-naming-strategy`; a swagger-core
  `ModelResolver` with SNAKE_CASE fixes the schema names.
- seed.sh is safe to re-run: a client that already exists (409) is skipped
  with its documents, so a second run adds nothing.

## Scenarios

| ID | Scenario | Priority | Level | Defect it catches |
| --- | --- | --- | --- | --- |
| O1 | the `Client`, `Document`, hit and request schemas use the JSON names (`first_name`, `social_links`, `client_id`, `matched_fields`, `matched_by`); `/search` items are `SearchHit`, a `oneOf` `ClientHit`/`DocumentHit` with discriminator `type` (`client`, `document`) | P1 | integration (`./gradlew check`) | Swagger shows a request body the API rejects, or an empty item schema |
| O2 | each operation documents every response with a `Problem` schema: `POST /clients` 400, 401, 409; `POST /clients/{id}/documents` 400 (body, length, malformed id), 401, 404, 503; `GET /search` 400, 401; `Problem` has `title`, `status`, `detail` and the 400's `errors[]` of `field`, `message` | P1 | integration | a reviewer cannot see what fails and how |
| O3 | responses are typed `application/json` (problems `application/problem+json`), not `*/*` | P2 | integration | clients guessing the media type |
| O4 | `GET /search` has the two brief examples as response examples, taken from real responses on the seeded data, each item's keys equal to its hit schema's properties; the two POSTs have request examples | P2 | integration | examples missing or drifting from the code |
| O5 | `info` has a title, a description and the version | P3 | integration | "OpenAPI definition v0" in Swagger UI |
| S1 | seed.sh against a local stack: every corpus client and document 201; a second run skips every client (409) and adds nothing; without the access key it fails on 401; without an OpenAI key it fails on the first document with the client id and the remaining documents named | P1 | system (run) | a broken seed leaving the demo empty, duplicated or half-loaded without saying so |
| R1 | every curl in the README runs as written against a seeded local stack, and its shown response matches the real shape; the README has each F9 section (what it does, API, both examples, run with and without a key, demo URL without the key, design with links, production path, next steps, harness) | P1 | system (run) and review | a README a reviewer cannot follow, or a missing section |
| G1 | `git log -p --all` has no `sk-` key, `.env` was never tracked, the README holds no key | P1 | run | a leaked key |
| A1 | the init acceptance checklist on a fresh clone: `./init.sh` passes, and a fresh agent answers what the repo is, how it is organized, how to run and verify it, and what is next, from the repo alone | P1 | run | a repo a newcomer cannot pick up |
| E1 | human: deploy, `scripts/seed.sh` against the demo, then `./scripts/e2e.sh http://<ec2-ip>:8080 <access-key>` and "address proof" returning the corpus bill | P1 | system | the deployed demo broken or empty |

## Out of scope

- Swagger UI rendering in a browser (the project profile excludes browser
  modes); `/v3/api-docs` is what it renders.

## Not test-first, verified by running

- README (R1), seed.sh (S1), the secret scan (G1), the acceptance
  checklist (A1); the deploy and the demo e2e run (E1) are the human's.

## Plan review (qa-pilot, 2026-12-18)

Accepted: 401 on every operation and the 400 `errors` in the Problem
schema (O2); the hit `oneOf` with its discriminator (O1); examples checked
against the hit schemas (O4); seed failures loud, with the client id when a
document fails (S1: no GET endpoint exists to recover it otherwise); the
README sections (R1); seeding the demo (E1); `.env` and README checks
(G1). O1-O5 run in `./gradlew check`.
