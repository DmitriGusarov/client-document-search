# Failure log

One row per failed or reworked agent task (GOV-02). Attribute each to exactly
one layer: task specification, context, environment, verification, or state.
When one layer keeps appearing, that is where the harness needs work.

| Date | Task | What went wrong | Layer | Harness change made |
| --- | --- | --- | --- | --- |
| 2026-12-17 | init session, skeleton | The generated `contextLoads` test failed: with no OpenAI key property, the OpenAI SDK refuses to build its clients | environment | `application.properties` defaults the key to `not-set`; recorded in `DECISIONS.md` |
| 2026-12-17 | init session, ArchUnit | `./gradlew check` failed on the formatting of the new `ArchitectureTest` | verification | `CLAUDE.md` names `./gradlew spotlessApply` next to the lint command |
| 2026-12-17 | init session, fresh-session test | A fresh session had to infer the base package from `src/` and could not tell when `recordFixtures` appears | context | `CLAUDE.md` names `com.nevis.searchservice` and says the recorder comes with F4 |
| 2026-12-17 | F1, first red run | Test and handler code used APIs that do not exist in this stack: `MockMvcTestResult` (it is `MvcTestResult`) and Jackson 3's protected `NamingBase.translate` | context | none; the compiler caught both before any test ran |
| 2026-12-17 | F1, qa-pilot audit | The first test version did not compare the returned `id` with the row and checked blank values for `last_name` only | verification | the test plan now lists both sides of each boundary per field; the audit before `passing` (docs/TESTING.md) caught it |
| 2026-12-17 | F2, mutation check | The `"   "` cases in `DemoStartupCheckTest` passed even with `isEmpty` in the check: `ApplicationContextRunner.withPropertyValues` trims values, so the check only ever saw `""` | verification | the test passes properties through a `MapPropertySource`; mutating each test's subject before `passing` caught it |
| 2026-12-17 | F2, qa-pilot audit | Only one 401 test checked the content type; once all did, real Tomcat showed the filter's 401 as `application/problem+json;charset=ISO-8859-1` because it wrote through `getWriter()` | verification | the filter writes UTF-8 bytes; every 401 case asserts the problem body through `assertUnauthorized` |
| 2026-12-17 | F2, qa-pilot audit | An exported `APP_SECURITY_ACCESS_KEY` or `SPRING_PROFILES_ACTIVE` changed test results (20 of 20 `CreateClientTest` cases failed with a key exported) | environment | the Gradle `test` task removes both variables; proven red without the removal, green with it |
| 2026-12-17 | F3, V12 (no `.env` in the image) | First proof grepped `docker save` output for a marker and found 0, but layers there may be compressed, so 0 proved nothing | verification | probed the build context itself with a busybox `COPY . /ctx` build, plus a control without `.dockerignore` that does show `.env` |
| 2026-12-17 | F4, mutation check | C7 passed with a 20-chunk cap: Spring AI folds the rest of the text into one oversized last chunk, so "the last chunk ends with the content's end" still held | verification | C7 also asserts every chunk is at most 400 tokens; the cap mutation now fails it |
| 2026-12-17 | F4, mutation check | The `keepSeparator` mutation survived because Spring AI 2.1 already defaults it to true; the code comment claimed the opposite | verification | read the builder's defaults with javap, fixed the comment, mutated to `false` instead (caught by C6) |
| 2026-12-17 | F4, mutation run | Stopping the slow mutation run left one mutation (`profile-index`) in `Chunker.java` | process | restored from the mutation backup and diffed; the new helper restores the file before reading results, and runs only the mutated class's tests |
