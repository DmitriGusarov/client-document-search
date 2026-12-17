# Implementation plan

Planning document for building the service described in `ARCHITECTURE.md`,
with the reasons in `DECISIONS.md`. It does not stay in the repo. The init
session (Task 0) turns it into repo artifacts and then deletes it, so that each
rule and each piece of scope lives in exactly one place (harness rules STA-06
and INS-08):

| Content here | Goes to |
| --- | --- |
| Features F1-F9 (behaviour, verification, required tests) | `feature_list.json` (tests in each feature's `notes`) |
| Appendix A, testing conventions | `docs/TESTING.md` |
| Appendix B, hard constraints and definition of done | `CLAUDE.md` |
| Appendix C, Claude Code permissions | `.claude/settings.json` |
| Your general engineering rules | `docs/ENGINEERING-RULES.md` |
| Commit message rules (`claude/COMMIT-MESSAGES.md`) | `docs/COMMIT-MESSAGES.md` |

Deadline: submit by 2026-12-23. Suggested pace: Task 0 on 12-17; F1-F3 on
12-18; F4-F5 on 12-19; F6-F7 on 12-20; F8 on 12-21; F9 on 12-21 or 12-22;
review and fixes on 12-22; submission on 12-23.

## Human steps

These need you, not the agent:

1. Create the public GitHub repository and turn on secret scanning with push
   protection.
2. Run Claude Code on your own machine with Docker running. Testcontainers
   needs Docker, so a cloud session without it fails every integration test.
3. Run the fixture recorder with your OpenAI key when the agent asks (F4, and
   again in F8).
4. Create the EC2 instance, its security group and `.env`, and run the deploy
   commands from `docs/DEPLOY.md` (F3 and F9).
5. Make the GHCR package public after the first push, and set a spending
   limit in the OpenAI account.
6. Approve every `git push` when Claude Code asks.
7. Submit through the Ashby link: the repo URL, the demo URL and the access
   key. The key never goes into the repo.

## Task 0: Init session (harness only)

Follows `playbooks/init-new-repo.md` from harness-rules. No feature code.

1. **Skeleton** from Spring Initializr: Gradle Kotlin DSL, Java 21, Spring
   Boot 4.2.x, Jar. Dependencies: Spring Web, Validation, JDBC API,
   PostgreSQL Driver, Flyway (with the Postgres module), OpenAI (Spring AI),
   Actuator, Testcontainers. Add by hand: springdoc-openapi 3.x
   (`springdoc-openapi-starter-webmvc-ui`), Spotless, ArchUnit (JUnit 5),
   `com.pgvector:pgvector`, the JaCoCo plugin.
2. **Check two assumptions** and record each result as a new entry in
   `DECISIONS.md`:
   - a springdoc 3.x release works with Boot 4.2 (`/v3/api-docs` returns
     200). If not, fall back to Boot 4.1 with Spring AI 2.0.x;
   - the application context starts with `spring.ai.openai.api-key=not-set`
     and with a blank key. If a blank key fails, note the fix for F4.
   The context-load test that proves this stays as the first passing test.
3. **Pin versions:** Gradle wrapper committed, Java toolchain 21, Gradle
   dependency locking with a committed lockfile.
4. **Command surface**, listed in `CLAUDE.md`:

   | Purpose | Command |
   | --- | --- |
   | setup | `./gradlew assemble` |
   | dev | `docker compose up --build` |
   | test | `./gradlew test` |
   | lint | `./gradlew spotlessCheck` |
   | check | `./gradlew check` (Spotless, tests, ArchUnit, feature-list validator, JaCoCo report) |

5. **Containers:** multi-stage `Dockerfile` (runtime `eclipse-temurin:21-jre`
   with `curl`), `docker-compose.yml` with `app` and `db` (healthchecks,
   named volume, no published database port,
   `OPENAI_API_KEY: ${OPENAI_API_KEY:-not-set}`), `.env.example`, and `.env`
   in `.gitignore`.
6. **CI:** a GitHub Actions workflow that runs `./gradlew check` on every
   push and pull request. Image publishing is F3.
7. **Harness files:**
   - `CLAUDE.md` from the template, at most 200 lines with no `[replace:`
     markers, including Appendix B. Topic docs are named as plain paths with a
     "read when" line, not as `@` imports.
   - `ARCHITECTURE.md` and `DECISIONS.md`, already in the repo.
   - `docs/TESTING.md` from Appendix A.
   - `docs/ENGINEERING-RULES.md` with your rules, word for word.
   - `.claude/settings.json` from Appendix C.
   - `PROGRESS.md`, `docs/failure-log.md`, `init.sh`.
   - `feature_list.json` with F1-F9 below. Each feature has its `id`,
     `behavior`, `verification` (exact commands), `state: not_started`, empty
     `evidence`, and its required tests in `notes`. Add
     `scripts/check-feature-list.py`, called from `./gradlew check`.
8. **Architecture tests:** `ArchitectureTest` with every rule from
   `ARCHITECTURE.md`, importing main classes only. Set
   `archRule.failOnEmptyShould=false` in `archunit.properties`, since some
   rules match no classes yet.
9. **qa-pilot:** run its onboarding once.
10. **Delete this plan** from the repo in the same commit that adds
    `feature_list.json`, `docs/TESTING.md` and `CLAUDE.md`.
11. **Acceptance:** run the playbook's checklist on a fresh clone, including
    the fresh-session test, and commit the clean baseline.

Everything in Task 0 is verified by running it.

## Features

Each feature is one session. "Tests first" lists the tests to write before the
code; the session adds what its test planning and qa-pilot find. Each feature
that changes the API also extends `scripts/e2e.sh`.

### F1 `create-client`

- **Behaviour:** an advisor can create a client with `POST /clients`. Invalid
  input gets 400 and a duplicate email in any letter case gets 409.
- **Scope:**
  - Flyway `V1`: the `clients` table and the unique index on `lower(email)`;
  - `common`: base exceptions, the `@ControllerAdvice` extending
    `ResponseEntityExceptionHandler`, snake_case JSON;
  - `client`: web, service and repository for creation;
  - `scripts/e2e.sh <base-url> [access-key]` with the client journey.
- **Tests first** (integration):
  - 201 with the generated `id` and every field echoed; the email is stored
    and returned in the case it was sent;
  - `social_links` missing or `null` gives `[]`; `description` is optional;
  - 400 as `ProblemDetail` for: missing `first_name`, blank `last_name`,
    missing or invalid email, `social_links` of `[null]` or `[""]`,
    malformed JSON;
  - 409 for a duplicate email in the same case and in another case.
- **Verification:** `./gradlew check`; `docker compose up --build -d`, then
  `scripts/e2e.sh http://localhost:8080`.

### F2 `access-key`

- **Behaviour:** when an access key is configured, every request except
  health, Swagger UI and API docs needs a valid `X-API-Key`, otherwise 401.
  The `demo` profile refuses to start without an access key and a real
  OpenAI key.
- **Scope:** the filter in `common` (writes its own `ProblemDetail`); the
  `demo` profile startup checks; the springdoc `apiKey` scheme; `e2e.sh`
  sends the key when given.
- **Tests first:**
  - integration, with a key configured: no header gives 401, a wrong key
    gives 401, the right key reaches `POST /clients`; health, Swagger UI and
    API docs answer without a key;
  - integration, with no key configured: requests pass;
  - `ApplicationContextRunner`: the `demo` profile fails without an access
    key, with a blank OpenAI key and with `not-set`, and starts with both
    keys set.
- **Verification:** `./gradlew check`; `scripts/e2e.sh` against compose
  started with an access key.

### F3 `deploy-skeleton`

- **Behaviour:** every push to `main` publishes a `linux/amd64` image to
  GHCR, and the demo on EC2 serves `POST /clients` behind the access key.
- **Scope:** the CI publish job; `docs/DEPLOY.md` (EC2 t3.small, security
  group with the app port and SSH from one IP, Docker install, `.env`,
  `docker compose pull` and `docker compose up -d --no-build`, JVM heap
  cap). The deploy itself is your step.
- **Tests:** none; this is verified by running it.
- **Verification:** the CI publish job succeeds; after your deploy,
  `scripts/e2e.sh http://<ec2-ip>:8080 <key>` passes, and a request without
  the key gets 401.

### F4 `ai-and-fixtures`

- **Behaviour:** the `ai` package embeds text, enriches documents and splits
  content into chunks through Spring AI, failing fast without a key, and tests
  replay recorded OpenAI outputs from a committed fixture file.
- **Scope:**
  - `EmbeddingGateway`; `EnrichmentGateway` (structured output into a record
    with summary, type and tags); `Chunker` wrapping `TokenTextSplitter`
    (400 tokens, 50 overlap); `AiUnavailableException`; fail fast without a
    network call on a blank or `not-set` key;
  - the corpus at `src/test/resources/fixtures/corpus.json`: a client at
    `neviswealth.com`, a utility bill, a passport scan, a bank statement with
    an invoice number, an employment contract, an investment review;
  - recorded fakes for `EmbeddingModel` and `ChatModel` (Appendix A);
  - the recorder `./gradlew recordFixtures`, which you run with your key.
- **Tests first:**
  - unit: a short text gives one chunk; a long text gives overlapping
    chunks; the title prefix is only on the embedded text; the profile chunk
    text is assembled correctly; the gateways fail fast on a blank or
    `not-set` key and make no network call;
  - fakes: a recorded text returns its recording; an unrecorded text fails
    with a message naming the text; the failure switch makes the next call
    throw; deterministic mode returns the same vector for the same text.
- **Verification:** `./gradlew check`; you run `./gradlew recordFixtures`
  and the agent commits `openai-recordings.json`.

### F5 `add-document`

- **Behaviour:** an advisor can add a document to a client. It is enriched,
  chunked, embedded and stored in one transaction, with 400, 404 and 503 as
  specified.
- **Scope:** Flyway `V2` (the vector extension, `documents`,
  `document_chunks`, indexes); the creation pipeline in the order from
  `ARCHITECTURE.md`; one `@Transactional` repository method writing the
  document, its `tsv` and its chunks as a batch; `e2e.sh` adds a document.
- **Tests first** (integration):
  - recorded fixtures: 201 for the utility bill with summary, type and tags;
    one `documents` row with a non-empty `tsv`; content chunks plus one
    profile chunk;
  - deterministic mode:
    - with a small limit set in the test, limit - 1 and limit give 201 and
      limit + 1 gives 400;
    - blank title or content gives 400; a malformed UUID gives 400;
    - an unknown client gives 404 with no model call;
    - enrichment failing gives 201 without summary, type and tags and with
      no profile chunk;
    - embedding failing gives 503 and leaves no rows in either table;
    - a `not-set` key gives 503 with a message that the key is not set.
- **Verification:** `./gradlew check`; `scripts/e2e.sh` locally with a real
  key.

### F6 `client-search`

- **Behaviour:** `GET /search?q=` returns matching clients as a typed list.
  Every word of `q` must match first name, last name, email or description.
  A missing or blank `q` gets 400.
- **Scope:** `search` controller and service; the `client` search repository
  with escaping, `matched_fields`, ordering by last name, first name, id, and
  the cap of 10; `e2e.sh` searches "NevisWealth".
- **Tests first:**
  - unit: escaping (backslash first, then `%` and `_`); splitting on runs of
    spaces and tabs;
  - integration:
    - "NevisWealth" finds `john.doe@neviswealth.com` with
      `matched_fields: ["email"]`;
    - "John NevisWealth" finds him; "John Smith" does not;
    - matching ignores letter case and covers the description;
    - `%`, `_` and `\` in `q` match literally;
    - 10 and 11 matching clients both return exactly 10, in order;
    - a missing, empty or whitespace-only `q` gives 400;
    - each item has `type: "client"` and the client's fields.
- **Verification:** `./gradlew check`; `scripts/e2e.sh`.

### F7 `keyword-document-search`

- **Behaviour:** `GET /search` also returns documents found by full-text
  search, after the clients, with `ts_headline` snippets, `matched_by:
  ["keyword"]` and a cap of 20.
- **Scope:** the keyword leg (`websearch_to_tsquery('english', q)`,
  `ts_rank_cd`, top 50) in the `document` search repository and service;
  document hits in the typed list without `content`; `e2e.sh` searches an
  invoice number.
- **Tests first** (integration):
  - recorded fixtures: an invoice number from the bank statement finds it;
    a word from a document's tags finds it; hits have the fields from
    `DECISIONS.md` and no `content`;
  - deterministic mode: 20 and 21 matching documents both return exactly 20;
  - clients come before documents.
- **Verification:** `./gradlew check`; `scripts/e2e.sh`.

### F8 `semantic-search`

- **Behaviour:** document search combines a semantic leg with the keyword leg
  through Reciprocal Rank Fusion, so "address proof" finds the utility bill.
  If the query cannot be embedded, search falls back to keyword-only results
  and sets `X-Search-Mode: keyword-only`.
- **Scope:**
  - the semantic leg: `set_config` with a text value, 50 candidates, the
    threshold, the best chunk of either kind per document;
  - RRF as a pure function (k from config, ties by id) and `matched_by`;
  - the snippet rules (keyword-only hit: headline; semantic hit: best content
    chunk, else headline);
  - the fallback and its header, declared on the controller;
  - test queries added to the corpus; you re-run the recorder;
  - the threshold calibrated on the recordings, with the value and the
    scores behind it recorded in `DECISIONS.md`;
  - `e2e.sh` searches "address proof".
- **Tests first:**
  - unit, RRF: a document in both lists ranks above single-list documents;
    one list empty; ties broken by id; the cap;
  - unit, snippets: a keyword-only hit gets a headline; a semantic hit gets
    its best content chunk even below the threshold; a hit on the profile
    chunk alone gets a headline;
  - integration, recorded fixtures:
    - "address proof" returns the utility bill first, with `semantic` in
      `matched_by` and a snippet from the bill's text, not its tags;
    - an unrelated query returns no documents;
    - inside the search transaction, `SHOW hnsw.ef_search` returns 100;
  - integration, failure switch: keyword-only results and the header.
- **Verification:** `./gradlew check`; `scripts/e2e.sh` locally with a real
  key.

### F9 `docs-and-demo`

- **Behaviour:** a reviewer can understand, run and try the service from the
  README, Swagger UI and the seeded demo.
- **Scope:**
  - the README, leading with what the service does, the API and the two
    brief examples with real requests and responses. Then:
    - running with and without an OpenAI key, and the demo URL (the key
      goes with the submission, never in the repo);
    - the design and trade-offs, linking `DECISIONS.md` and
      `ARCHITECTURE.md`;
    - the production path (TLS, RDS and ECS, Bedrock for client data) and
      next steps;
    - how the repo was built with an agent harness;
  - complete OpenAPI annotations: examples, error responses;
  - `scripts/seed.sh <base-url> [access-key]` using the corpus;
  - the final deploy and seeding (your steps).
- **Tests:** none; verified by running.
- **Verification:** `./gradlew check`; `scripts/e2e.sh` against the demo;
  the init acceptance checklist on a fresh clone; no secret in the git
  history.

## Task 10: Independent review

A fresh session that wrote none of the code reviews the whole solution as a
strict senior reviewer. It checks:

- every brief requirement, with evidence;
- every rule in `docs/ENGINEERING-RULES.md` and boundary in `ARCHITECTURE.md`;
- the whole test suite, with qa-pilot's audit;
- whether the tests catch real defects: it breaks core logic deliberately
  (RRF, escaping, snippets, error mapping, the creation order, the fallback)
  and confirms a test fails each time.

Findings go to `docs/review/<date>.md` in WHAT / WHY / FIX form, critical
first. Fixes happen in a follow-up session.

## Appendix A: `docs/TESTING.md`

The init session writes this file with the following content.

```markdown
# Testing

Read when: planning or writing tests for a feature, or deciding whether
something should be built test-first.

## Test-first or verified by running

- Test-first (TDD): domain logic, validation, error mapping, SQL, the HTTP
  contract. For each behaviour: write the test, see it fail for the right
  reason, write the minimum code, refactor with the tests green, commit.
- Verified by running: build configuration, Dockerfile, compose, CI,
  scripts, the fixture recorder, deployment. Record the command and its
  result as evidence in feature_list.json.

## Levels

| Level | What | Where |
| --- | --- | --- |
| Unit | Pure logic, no Spring: RRF, LIKE escaping, snippet choice, chunking | `src/test/java`, next to the class under test |
| Integration | `@SpringBootTest`, MockMvc, Testcontainers (`pgvector/pgvector`) | `src/test/java`, one class per endpoint behaviour |
| Architecture | ArchUnit rules from ARCHITECTURE.md | `src/test/java/<root>/architecture/ArchitectureTest.java` |
| End to end | `scripts/e2e.sh <base-url> [access-key]` against a running stack | runs locally and against the demo, not in CI |

Integration tests assert the HTTP status, the response body and the database
rows. Each feature that changes the API extends `e2e.sh`.

## Fakes and fixtures

- Only Spring AI's `EmbeddingModel` and `ChatModel` are faked. Nothing of our
  own is mocked; the database is real.
- The fakes serve `src/test/resources/fixtures/openai-recordings.json`, keyed
  by the exact input text, and fail on any text they have no recording for,
  naming it.
- A per-test switch makes the next call throw; it resets after each test.
- Deterministic mode (opt-in per test) returns stable hash-based vectors and
  canned enrichment. Use it only for tests about validation, limits and
  failure paths. Ranking tests always use recordings.
- Tests set `spring.ai.openai.api-key=test`, so the gateways reach the fakes.
- The corpus is `src/test/resources/fixtures/corpus.json`, shared with
  `scripts/seed.sh` and `scripts/e2e.sh`.
- Only the human runs `./gradlew recordFixtures`: it needs a real key and
  costs money. Re-record after any change to chunking, the enrichment prompt,
  a model, or the corpus.

## Good tests

- Names say the behaviour and the condition, for example
  `returns409WhenEmailDiffersOnlyInLetterCase`.
- Every limit is tested on both sides: limit - 1, limit, limit + 1.
- Assert outcomes, not calls. The one exception is "no model call before the
  404", because not calling OpenAI is the requirement.
- No redundant tests: each one must be able to catch a defect the others
  miss.

## Coverage and qa-pilot

- `./gradlew check` writes the JaCoCo report to
  `build/reports/jacoco/test/html`. There is no threshold: read it for
  untested branches that matter.
- Before a feature is marked passing, run qa-pilot's audit of that feature's
  tests, fix gaps that could hide a real defect, and note ignored findings in
  the evidence.
```

## Appendix B: `CLAUDE.md` content

**Hard constraints** (their own section, at the top):

- Never commit `.env` or any key. Never read `.env`, and never print, log or
  echo a secret.
- Default tests never call OpenAI.
- Never remove or weaken a test or a check to make work pass.
- Never mark work done without runnable evidence.
- Ask before changing an entry in `DECISIONS.md` or a rule in
  `ARCHITECTURE.md`. Record new decisions in `DECISIONS.md`.
- Work on one feature at a time, from `feature_list.json` only.
- Human-only actions. Stop and give the human the exact commands for:
  - anything on EC2, including SSH;
  - `./gradlew recordFixtures` (needs a real key, costs money);
  - `git push` (approved per push), and never `git push --force`;
  - `docker compose down -v` (deletes the database volume);
  - changing GitHub, GHCR or OpenAI account settings.

**Definition of done** for a feature:

- its behaviour is implemented, and its verification from
  `feature_list.json` ran and passed;
- qa-pilot audited the feature's tests, and gaps that could hide a real
  defect are fixed;
- the JaCoCo report was read for the feature's code, and untested branches
  that matter are covered;
- every line of code and test written in the session was reread; dead code,
  unused methods and needless complexity are removed;
- the evidence is in `feature_list.json`, `PROGRESS.md` is updated, non-obvious
  choices are in `DECISIONS.md`, and anything that failed or was reworked
  has a line in `docs/failure-log.md`;
- `./init.sh` still works from a fresh clone.

**Topic docs** (plain paths, each with "read when"): `ARCHITECTURE.md`,
`DECISIONS.md`, `docs/TESTING.md`, `docs/ENGINEERING-RULES.md`,
`docs/COMMIT-MESSAGES.md`, `docs/DEPLOY.md` (from F3).

## Appendix C: `.claude/settings.json`

```json
{
  "permissions": {
    "allow": [
      "Bash(./gradlew:*)",
      "Bash(./init.sh)",
      "Bash(./scripts/e2e.sh:*)",
      "Bash(docker compose:*)",
      "Bash(git status)",
      "Bash(git diff:*)",
      "Bash(git log:*)",
      "Bash(git add:*)",
      "Bash(git commit:*)"
    ],
    "deny": [
      "Read(./.env)",
      "Bash(./gradlew recordFixtures:*)",
      "Bash(docker compose down -v:*)",
      "Bash(git push --force:*)",
      "Bash(ssh:*)"
    ]
  }
}
```

`git push` is in neither list, so Claude Code asks before each push. These
permissions keep honest mistakes from happening; the hard constraints in
`CLAUDE.md` are the rule.
