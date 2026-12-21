# Session handoff: F11-search-quality (active)

`./gradlew check` passes (280 tests). Done and verified: findings 2, 4, 5,
6 and the audit fixes (docs/qa/audit-report-F11.md): e2e.sh on a compose
stack, EXPLAIN uses the HNSW index, 17 mutations caught.

Waiting on the human: finding 11a. The corpus document "Utility bill Q1"
and the test `findsADocumentThatSaysUtilityBillByMeaningForAddressProof`
are in `git stash` ("stash@{0}", corpus.json and SearchHybridTest.java).
After `git stash pop` the human runs `./gradlew recordFixtures
-PmissingOnly` (a new document, so missing-only is enough). Then adapt to
the recording: the exact "address proof" list in
`findsTheUtilityBillFirstForAddressProof...`, the keyword-only
`singleElement` in the fallback tests, and SearchDocumentsTest:130 if the
new document is tagged "proof of address".

Then finding 9: re-seed a fresh stack and regenerate the README examples
and `SearchExamples` from that one run. Then F11 evidence, PROGRESS.

Not pushed: everything after 03ba84f; the human approves each push.
