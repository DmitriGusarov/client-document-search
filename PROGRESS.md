# Progress

Read at session start. Update before session end. Keep it short: older
session entries can be deleted once their content is in git history.

## Current verified state

- Latest verified commit: "Fix what the qa-pilot audit found in the T13 tests".
- Full verification (`./gradlew check`): passing (startup tests, ArchUnit,
  feature-list validator, 295 tests). Needs Docker running for Testcontainers.
- Active feature: none. T13-final-review is `passing`: findings 1 to 8 of
  `docs/review/2026-12-22-final.md` are fixed in the repo; `docs/brief.md`
  replaced the PDF (finding 16), and qa-pilot audited the new tests.
- The EC2 demo (eu-north-1, reached through SSM, no SSH) runs the code from
  before F10. `ff312c4` is on `origin/main`; the T13 commits still need a
  push, then the demo needs a redeploy and its missing data (next steps).
- CI: green on main. Run #1 (50327586842, commit 3a69bc5) failed at
  `spotlessJavaCheck` because Spotless's formatter version depended on
  the Gradle daemon's JVM (17 here, 21 in CI); after the fix, run
  50780720078 (commit 4afda89) passed `check` and `publish`, and
  `ghcr.io/dmitrigusarov/client-document-search:latest` exists.

## Done

- [x] Init session: Spring Boot 4.2 skeleton, two stack checks (DECISIONS.md),
      lockfile, Spotless, JaCoCo, Dockerfile and compose, CI workflow,
      ArchUnit rules, harness files, qa-pilot onboarding
      (`docs/qa/project-profile.md`), acceptance checklist on a fresh clone
- [x] F1-create-client: `POST /clients`, 400 and 409 as ProblemDetail,
      `scripts/e2e.sh` (evidence in `feature_list.json`)
- [x] F2-access-key: `X-API-Key` filter, `demo` startup check, OpenAPI
      `apiKey` scheme (evidence in `feature_list.json`)
- [x] F8-semantic-search: semantic leg, RRF, snippets and the keyword-only
      fallback (evidence in `feature_list.json`)
- [x] F7-keyword-document-search: document hits from full-text search,
      after the clients (evidence in `feature_list.json`)
- [x] F6-client-search: `GET /search?q=` with client hits, every word
      matching some field (evidence in `feature_list.json`)
- [x] F5-add-document: `POST /clients/{id}/documents` with enrichment,
      chunks, embeddings and one transaction (evidence in `feature_list.json`)
- [x] F4-ai-and-fixtures: AI gateways, chunker, recorded fakes, recorder and
      the committed recordings (gpt-6-luna, text-embedding-3-small)
- [x] F9-docs-and-demo: README, OpenAPI, seed.sh; the EC2 demo seeded and
      `e2e.sh` passing there (evidence in `feature_list.json`)
- [x] F3-deploy-skeleton: CI publishes the image to GHCR, the package is
      public, the demo runs on EC2 behind the access key, reached through
      SSM (evidence in `feature_list.json`)
- [x] T10-independent-review: `docs/review/2026-12-21.md`, 15 findings
- [x] F10-api-hardening: OpenAI time limits, NUL and length limits, the
      catch-all 500 (evidence in `feature_list.json`)
- [x] F11-search-quality: ranked and paged clients, per-document semantic
      candidates, the utility-bill example, README and Swagger examples
      from one run (evidence in `feature_list.json`)
- [x] F12-test-and-architecture-gaps: ArchUnit by package, web calls only
      its own service, limits on both sides, fixed ids in order tests,
      production leftovers (evidence in `feature_list.json`)

- [x] T13-final-review: `docs/review/2026-12-22-final.md`, its findings 1
      to 8 and 16 (evidence in `feature_list.json`)

## In progress

- none

## Known issues

- `build.gradle.kts:86` uses the deprecated `by tasks.registering`
  (Gradle 9.6+ warns; Gradle 10 removes it). Left unchanged on purpose.

- `./gradlew recordFixtures` prints `BUILD SUCCESSFUL` even when an
  enrichment fails; read its output for `Enrichment of ... failed`.
  `FixtureRecorderTest` catches an incomplete file before it is committed.

## Next steps

1. The human pushes the T13 commits and redeploys the demo. `seed.sh` skips a client that
   already exists together with its documents, so on the seeded demo the
   new corpus document "Utility bill Q1" is added by hand: one
   `POST /clients/{Marco Bianchi's id}/documents` with its title and
   content from `corpus.json`. Then John Doe and his bill, with the two
   `POST` requests in README "Examples" (README "Demo" says they are there).
2. Submit by 2026-12-23.

## Human to-dos

These need the human, not the agent:

1. Turn on secret scanning with push protection in the GitHub repository,
   if it is not on yet.
2. Run Claude Code on your own machine with Docker running; Testcontainers
   fails every integration test without Docker.
3. Run `./gradlew recordFixtures` with your OpenAI key when asked (F4, F8).
4. Put the demo URL only into the Ashby submission.
5. Set a spending limit in the OpenAI account.
6. Approve every `git push` when Claude Code asks.
7. Submit through the Ashby link: the repo URL, the demo URL and the access
   key. The key never goes into the repo.

## Session log

### 2026-12-22: T13-final-review, fixes

- Goal: the findings of `docs/review/2026-12-22-final.md`.
- Completed: findings 1 to 6 and 8, the repo side of 7, and the brief as
  Markdown (16). Findings 9 to 15 left as the review advises.
- Verification run and result: see T13 evidence in `feature_list.json`.
- Risk or unresolved issue: `./gradlew check` next to a compose stack
  or a second full suite swaps on this machine and runs over 8 minutes;
  run them in turn.
- Next best step: the push, the redeploy and the submission.

### 2026-12-21: F12-test-and-architecture-gaps

- Goal: review findings 8, 11b-e, 14 and 15.
- Completed: three ArchUnit rules (JDBC by package, plain domain
  records, web uses only its own service), the test gaps, the chunk-kind
  constants and Unicode splitting.
- Verification run and result: see F12 evidence in `feature_list.json`.
- Risk or unresolved issue: `bindsTheSearchDefaults` kept against the
  review's advice, with the mutation evidence in TESTING.md.
- Next best step: push, redeploy the demo, submit.

### 2026-12-21: F11-search-quality

- Goal: review findings 2, 4, 5, 6, 9 and 11a.
- Completed: client ranking and paging (`client_offset`,
  `X-Total-Clients`, `Link`), semantic candidates grouped by document,
  e2e.sh asserting behaviour, a DECISIONS entry on the threshold's
  limits, the "Utility bill Q1" corpus document (recorded by the human),
  README and Swagger examples from one run.
- Verification run and result: see F11 evidence in `feature_list.json`.
  The audit found a real bug: the next-page `Link` left `+` unencoded.
- Risk or unresolved issue: the demo runs pre-F10 code until the human
  pushes and redeploys.
- Next best step: F12-test-and-architecture-gaps.

### 2026-12-17: init session

- Goal: the harness only, no feature code.
- Completed: see "Done"; every step is its own commit.
- Verification run and result: `./gradlew check` passes; compose stack
  healthy with no `.env`; ArchUnit rules each fail on a probe violation;
  on a fresh clone with an empty Gradle home `./init.sh` exits 0 (JDK 21
  downloaded, 11 tests pass); a fresh session answered the five questions
  correctly from the repo alone.
- Risk or unresolved issue: CI has not run on GitHub yet.
- Next best step: F1-create-client.

### 2026-12-17: F1-create-client

- Goal: create clients with `POST /clients`, 400 and 409 as specified.
- Completed: V1 migration, client domain, ProblemDetail error mapping,
  `scripts/e2e.sh`, test plan and qa-pilot audit in `docs/qa/`.
- Verification run and result: see F1 evidence in `feature_list.json`.
- Risk or unresolved issue: `ARCHITECTURE.md` does not yet say that domain
  records live in the domain root package (recorded in `DECISIONS.md`);
  waiting for the human's answer before changing it.
- Next best step: F2-access-key.

### 2026-12-17: F2-access-key

- Goal: an access key on every request except health and the API docs; a
  `demo` profile that cannot start open or without a real OpenAI key.
- Completed: `AccessKeyFilter`, `DemoStartupCheck`, `OpenApiConfig`, compose
  and `.env.example` variables, the 401 step in `scripts/e2e.sh`, test plan
  and audit in `docs/qa/`.
- Verification run and result: see F2 evidence in `feature_list.json`.
  Port 8080 on this machine was held by a process outside the repo, so the
  stack ran on 18080 through a scratch override file.
- Risk or unresolved issue: the `ARCHITECTURE.md` question from F1 is still
  open; the demo is plain HTTP, so the key crosses the network in clear.
- Next best step: F3-deploy-skeleton.

### 2026-12-17: F3-deploy-skeleton (in progress)

- Goal: CI publishes the image; the demo on EC2 serves `POST /clients`
  behind the access key.
- Completed: the `publish` job, heap cap and restart policy in compose,
  `docs/DEPLOY.md`, test plan in `docs/qa/test-plans/`.
- Verification run and result: everything that runs on this machine
  passed (see `session-handoff.md`); the GitHub run and the deploy wait
  on the human.
- Risk or unresolved issue: the `publish` job has never run on GitHub.
- Next best step: the human parked the deploy; F3 is `blocked` and F4 is
  next. When the human pushes and deploys: V2, V10, V11, V13.

### 2026-12-17/18: F4-ai-and-fixtures

- Goal: AI gateways, chunker, recorded OpenAI fakes and the recorder.
- Completed: `ai` package, `OpenAiKeys`, fakes, corpus, recorder, the
  recordings file; test plan and audit in `docs/qa/`.
- Verification run and result: see F4 evidence in `feature_list.json`.
  Two recording runs failed before the third passed: the recorder dropped
  the OpenAI chat options, then `gpt-5-mini` turned out shut down; the
  human chose `gpt-6-luna` (DECISIONS.md).
- Risk or unresolved issue: the app's own call path to OpenAI (not the
  recorder) has not run live yet; the first live check is F5 on the
  compose stack with a key, or the demo.
- Next best step: F5-add-document.

### 2026-12-18: F5-add-document

- Goal: `POST /clients/{id}/documents` with enrichment, chunks, embeddings
  and one transaction; 400, 404 and 503 as specified.
- Completed: V2 migration, the document domain, the common 400/404/503
  exceptions, `e2e.sh` steps; test plan and audit in `docs/qa/`.
- Verification run and result: see F5 evidence in `feature_list.json`;
  `e2e.sh` passed against the compose stack with the human's key.
- Risk or unresolved issue: a `POSTGRES_PASSWORD` added to `.env` after
  the volume exists breaks the app's login (Postgres keeps the first
  password); `.env.example` should say so (F9).
- Next best step: F6-client-search.

### 2026-12-18: F6-client-search

- Goal: `GET /search?q=` returns client hits as a typed list.
- Completed: the client search query, `ClientSearchService`, the `search`
  domain, the e2e step; test plan and audit in `docs/qa/`.
- Verification run and result: see F6 evidence in `feature_list.json`.
- Risk or unresolved issue: parallel mutation runs need memory; on this
  machine two copies fit, four did not.
- Next best step: F7-keyword-document-search.

### 2026-12-18: F7-keyword-document-search

- Goal: `GET /search?q=` also returns documents found by keyword.
- Completed: the keyword query with ranking, cap and snippet,
  `DocumentSearchService`, `DocumentHit`, the e2e invoice step; test plan
  and audit in `docs/qa/`.
- Verification run and result: see F7 evidence in `feature_list.json`.
- Risk or unresolved issue: `docs/TESTING.md` now allows deterministic
  mode for keyword tests that need text the corpus lacks; the human
  should confirm that convention change.
- Next best step: F8-semantic-search.

### 2026-12-18: F8-semantic-search

- Goal: hybrid document search, so "address proof" finds the utility bill.
- Completed: the semantic leg, `HybridRanking` (RRF, semantic ranking,
  snippets), the keyword-only fallback and header, `recordFixtures
  -PmissingOnly`, loud missing recordings, the threshold calibration, the
  e2e step; plan, review and audit in `docs/qa/`.
- Verification run and result: see F8 evidence in `feature_list.json`.
- Risk or unresolved issue: the threshold margin is about 0.03 each side
  on six queries. pgvector 1.0 scans HNSW iteratively, so the ef_search
  reason in DECISIONS.md "Chunked embeddings" was rewritten with the
  human's approval, and the image is pinned to
  `pgvector/pgvector:1.0.0-pg17`.
- Next best step: F9-docs-and-demo.


### 2026-12-18: F9-docs-and-demo

- Goal: a reviewer can understand, run and try the service from the
  README, Swagger UI and the seeded demo.
- Completed: README, the OpenAPI document (snake_case schemas, every error
  as a Problem, the hit oneOf, real examples) with `OpenApiDocsTest`,
  `scripts/seed.sh`, the `.env.example` password note; plan and audit in
  `docs/qa/`.
- Verification run and result: see the F9 notes in `feature_list.json`.
- Risk or unresolved issue: the README examples are from a local stack;
  ids and dates differ on the demo. The deploy has never run.
- Next best step: the human's push and deploy, then T10.

### 2026-12-21: F3, CI formatting fix

- Goal: make CI green so `publish` puts the image on GHCR (F3 V2).
- Completed: CI run #1 failed only at `spotlessJavaCheck` (all tests
  passed). The local Gradle daemon ran on JDK 17 (`./gradlew --version`:
  "no Daemon JVM specified, using current Java home"), and Spotless 8.12.0
  picks google-java-format 1.28.0 there and 2.0.0 on CI's Java 21. The
  daemon JVM is now pinned to 21 and the formatter to 2.0.0, the 21 files
  are reformatted, and DECISIONS and the failure log are updated.
- Verification run and result: `./gradlew check` exit 0, 216 tests; the
  reformat changes no bytecode or constant (javap over 105 classes).
  After the push, CI run 50780720078 passed both jobs and published
  `:latest` and `:4afda89...`; F3 V2 evidence is in `feature_list.json`
  and F3 is `blocked` again.
  The human then made the package public; V11 passed (anonymous pull).
- Risk or unresolved issue: the EC2 deploy has never run.
- Later the same day: the human deployed, seeded and ran `e2e.sh` on EC2
  (all 10 steps); the agent checked health, Swagger, the 401s and that
  5432 is closed from outside.
- Then: the human reported the SSM deploy in eu-north-1 (no SSH); DEPLOY.md,
  V13 and DECISIONS.md were updated to match, V13 recorded, the README
  points to the submission for the demo URL, and F9 is `passing`.
- Then: the human confirmed V10; F3 is `passing`, and the old deploy
  decision is marked as partly superseded.
- Next best step: T10, the independent review.

### 2026-12-21: review triage and F10-api-hardening

- Goal: act on the independent review (docs/review/2026-12-21.md).
- Completed: T10 marked passing; the human chose findings for F10
  (findings 1, 3, 7a, 10), F11 (2, 4, 5, 6, 9, 11a) and F12 (8, 11b-e, 14,
  15), with pagination for client search and no cross-domain web calls;
  findings 12 and 13 are out. F10 done: time limits on OpenAI calls, NUL
  and length limits, a catch-all 500, two DECISIONS entries.
- Verification run and result: see F10 evidence in `feature_list.json`.
- Risk or unresolved issue: the demo runs the old image until the human
  redeploys after the push.
- Next best step: F11-search-quality.
