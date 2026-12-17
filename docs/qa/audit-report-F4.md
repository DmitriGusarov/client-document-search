# Audit report: F4-ai-and-fixtures tests
> qa-pilot:audit, 2026-12-17. Scope: `src/test/java/com/nevis/searchservice/{ai,fakeai}/`,
> `common/OpenAiKeysTest`, against `docs/qa/test-plans/F4-ai-and-fixtures.md` and
> `src/main/java/com/nevis/searchservice/ai/`.

## Baseline

- `./gradlew check`: passing, 117 tests before the audit.
- Mutations before the audit: 22 caught, 1 equivalent (`keepSeparator`
  already defaults to true in Spring AI 2.1; mutated to `false` instead).

## Findings

Four lenses (false-green, flakiness, simplicity, conventions), each verified
against the code.

### Important (all fixed)

1. **The enrichment prompt was never inspected.** Sending only the title
   passed every test, R1 included, since recorder and replay share the
   gateway. Fixed: a test captures the prompt and checks the instructions,
   the title and the whole content. Proven by mutation.
2. **G6 covered only the embedding side.** A real `ChatModel` in the test
   context went unnoticed. Fixed: the wiring test calls both gateways and
   counts both calls on the shared fake. Proven by mutation.
3. **Chat keys could depend on the platform line separator.** Fixed:
   `Recordings.chatKey` normalizes `\r\n`; a test proves a Windows-style
   prompt matches. Proven by mutation.

### Worth-fixing (all fixed)

4. `FakeOpenAiWiringTest` had its own context and container; it now shares
   `CreateClientTest`'s.
5. 1536 was declared twice; `EmbeddingGateway.DIMENSIONS` is the only one.
6. A test asserted a call count where an outcome test already covered it;
   removed. The gateway key tests keep `""` and `not-set` (whitespace
   belongs to `OpenAiKeysTest`).
7. `EnrichmentGatewayTest` used its own counter and failing model; the
   failure and key tests now use `FakeOpenAi`. Lambdas stay only where a
   test needs output the fakes cannot give.
8. Test names now state the condition.
9. `recordFixtures` no longer repeats the project toolchain.

### Dropped

- "The chat key ignores request options": a probe showed Spring AI 2.1 puts
  the structured-output format and JSON schema into the user message, and
  the request options are empty, so a prompt or schema change changes the
  key. A model change does not; DECISIONS.md already requires re-recording
  after one.

### Found after the audit

- JaCoCo showed the null branches of enrichment validation untested (79%).
  A missing field would have thrown a `NullPointerException` outside the
  gateway's `try`. Now tested (100%), proven by mutation.
- G7 also pins that no temperature is sent: gpt-5 models reject any but the
  default. Proven by mutation.

## What's healthy

- Every chunking boundary is tested on both sides with a non-periodic word
  cycle, so a wrong offset cannot line up by accident.
- R1 replays the whole corpus through recordings made by the real gateways.
- 29 mutations in total, all caught except the one equivalent.
