# client-document-search

A REST service for wealth advisors: register clients, attach documents to
them, and search across both with one query (Nevis backend home assignment,
`docs/brief.pdf`). Client search is lexical; document search is hybrid
(semantic plus keyword) over OpenAI embeddings.
Stack: Java 21, Spring Boot 4.2, Spring AI 2.1 (OpenAI), springdoc-openapi 3,
Postgres with pgvector, Flyway, Gradle Kotlin DSL, JUnit 5, Testcontainers,
ArchUnit. Versions are locked in `gradle.lockfile`. Base package:
`com.nevis.searchservice` (`<root>` in `ARCHITECTURE.md`).

## Hard constraints

Non-negotiable. Ask the human before doing anything this section forbids.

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
  - `./gradlew recordFixtures` (added in F4; needs a real key, costs money);
  - `git push` (approved per push), and never `git push --force`;
  - `docker compose down -v` (deletes the database volume);
  - changing GitHub, GHCR or OpenAI account settings.

## Commands

Prerequisites: a JDK 17+ to start the Gradle launcher, and Docker running
(Testcontainers and compose). Gradle downloads JDK 21 and runs its daemon
and the build on it (`gradle/gradle-daemon-jvm.properties`), so formatting
matches CI on any machine.

| Purpose | Command |
| --- | --- |
| Bootstrap (install + baseline check) | `./init.sh` |
| Setup | `./gradlew assemble` |
| Dev (app + Postgres on port 8080) | `docker compose up --build` |
| Tests | `./gradlew test` |
| Lint | `./gradlew spotlessCheck` (fix with `./gradlew spotlessApply`) |
| **Full verification** | `./gradlew check` (Spotless, tests, ArchUnit, `checkFeatureList`, JaCoCo report) |
| End to end (from F1) | `./scripts/e2e.sh <base-url> [access-key]` |
| Refresh the lockfile after a dependency change | `./gradlew resolveAndLockAll --write-locks` |

The app starts without an OpenAI key; copy `.env.example` to `.env` to set one.

## State artifacts

- `PROGRESS.md`: current verified state, next steps and the human's to-dos
- `feature_list.json`: the only source of scope; one `active` item at a time
- `DECISIONS.md`: what was decided and why, newest first
- `docs/failure-log.md`: one row per failed or reworked task
- `session-handoff.md`: written when a session stops mid-feature

## Session start

1. `pwd`: confirm you are in the repo root.
2. Read `PROGRESS.md`, then `feature_list.json`.
3. `git log --oneline -5`.
4. Run `./init.sh`. If the baseline fails, fix that before anything else.
5. Take the highest-priority unfinished feature and set it to `active`.

## Working rules

- One feature at a time. Finish or block it before starting another.
- Stay inside the active feature. No "while I'm here" changes; a change
  outside it is allowed only as a narrow fix for a blocker.
- Build test-first where `docs/TESTING.md` says so. No refactoring until the
  core behavior is verified.
- Record non-obvious choices in `DECISIONS.md` when you make them.
- Commit after each verified step, with a message written by
  `docs/COMMIT-MESSAGES.md`.

## Verification levels

1. Static: `./gradlew spotlessCheck` and compilation pass.
2. Runtime: `./gradlew check` passes and `docker compose up --build` reports
   the app healthy.
3. System: `./scripts/e2e.sh http://localhost:8080` against the compose stack
   (the golden journey; it exists from F1 and grows with each feature).

Do not move to a level while the one before it fails. Level 3 is required for
any change that crosses component boundaries.

## Topic docs

- `ARCHITECTURE.md`: domains, layers, dependency rules, data model, request
  flows, configuration. Read before adding a class, package or query, or
  crossing a boundary.
- `DECISIONS.md`: the reasons behind the design. Read before proposing an
  alternative to anything settled.
- `docs/TESTING.md`: test levels, fakes and recorded fixtures, what makes a
  good test. Read when planning or writing tests.
- `docs/ENGINEERING-RULES.md`: the human's engineering rules. Read before
  writing or refactoring code, and before reviewing a finished feature.
- `docs/COMMIT-MESSAGES.md`: what goes in a commit and how to word it. Read
  before every commit.
- `docs/qa/project-profile.md`: the qa-pilot project profile (API only, no
  browser modes). Read before running a qa-pilot skill.
- `docs/DEPLOY.md`: the EC2 demo and its human-only steps. Read before
  any deploy step.
- `docs/brief.pdf`: the assignment. Read when a requirement is unclear.

## Definition of done

A feature is done only when all of these are true:

- its behavior is implemented, and its verification from
  `feature_list.json` ran and passed;
- qa-pilot audited the feature's tests, and gaps that could hide a real
  defect are fixed;
- the JaCoCo report was read for the feature's code, and untested branches
  that matter are covered;
- every line of code and test written in the session was reread; dead code,
  unused methods and needless complexity are removed;
- the evidence is in `feature_list.json`, `PROGRESS.md` is updated,
  non-obvious choices are in `DECISIONS.md`, and anything that failed or was
  reworked has a line in `docs/failure-log.md`;
- `./init.sh` still works from a fresh clone.

## Session end

1. Run `./gradlew check`. Fix or record every failure.
2. Remove debug code, temp files and commented-out code.
3. Update `feature_list.json` and `PROGRESS.md`.
4. Write `session-handoff.md` if a feature is still `active`.
5. Commit. The next session must be able to run `./init.sh` immediately.
