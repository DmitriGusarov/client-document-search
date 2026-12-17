# Session handoff

Written 2026-12-17 because F4-ai-and-fixtures is still `active`.

## Where it stands

- Commit `3aa625f`: the `ai` package (Chunker, EmbeddingGateway,
  EnrichmentGateway), `common.OpenAiKeys`, the recorded fakes in
  `src/test/java/com/nevis/searchservice/fakeai/`, the corpus, the
  recorder and `./gradlew recordFixtures`.
- Verified: `./gradlew check` passes (121 tests); 29 mutations, all caught
  but one equivalent; qa-pilot audit in `docs/qa/audit-report-F4.md`, all
  findings fixed; JaCoCo 100% instructions and branches in `ai` and
  `OpenAiKeys`.
- Waiting on the human: `./gradlew recordFixtures` with a real key. The
  file `src/test/resources/fixtures/openai-recordings.json` does not exist
  yet.

## Next steps

1. When the file exists: read it (keys only, it holds no secret), write the
   test that every corpus document's enrichment, chunk texts and every
   query are recorded with 1536-dimension vectors, run `./gradlew check`,
   commit the file and the test.
2. If the run failed, the human's output names the cause (an API error, a
   rejected option, enrichment output that fails validation); fix it here.
3. Record evidence, mark F4 `passing`, update PROGRESS.md, delete this file.

## Watch out

- Port 8080 here is held by a process outside the repo; compose runs used a
  scratch override on 18080.
- F3-deploy-skeleton is `blocked`, parked by the human (push and EC2).
