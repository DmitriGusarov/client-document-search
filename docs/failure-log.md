# Failure log

One row per failed or reworked agent task (GOV-02). Attribute each to exactly
one layer: task specification, context, environment, verification, or state.
When one layer keeps appearing, that is where the harness needs work.

| Date | Task | What went wrong | Layer | Harness change made |
| --- | --- | --- | --- | --- |
| 2026-12-17 | init session, skeleton | The generated `contextLoads` test failed: with no OpenAI key property, the OpenAI SDK refuses to build its clients | environment | `application.properties` defaults the key to `not-set`; recorded in `DECISIONS.md` |
| 2026-12-17 | init session, ArchUnit | `./gradlew check` failed on the formatting of the new `ArchitectureTest` | verification | `CLAUDE.md` names `./gradlew spotlessApply` next to the lint command |
