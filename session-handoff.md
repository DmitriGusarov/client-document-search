# Session handoff: F11-search-quality (active)

Stopped mid-feature on 2026-12-21 (usage limit). `./gradlew check` passes.

Done in commit "Rank and page client search, group semantic candidates":
findings 2 (relevance order, `client_offset`, `X-Total-Clients`, `Link`),
5 (semantic candidates are documents, `vector-chunk-scan` 500), 6 (e2e.sh
asserts a bill found by meaning, plus `X-Total-Clients: 1`), 4 (DECISIONS
entry on the threshold's limits); ARCHITECTURE and README text updated.

Left for F11:
1. 11a: add a corpus document whose content says "utility bill" and a test
   that "address proof" finds it semantically; the human runs
   `./gradlew recordFixtures -PmissingOnly`. Adding it changes existing
   "address proof" expectations (SearchHybridTest fallback test).
2. 9: regenerate the README examples and `SearchExamples` from one seeded
   run (separate compose project on 18080, as in F10), and say up front
   that the bill's keyword match comes from enrichment.
3. EXPLAIN the new nearestChunks query on a stack: the HNSW index must
   still serve the inner ORDER BY ... LIMIT.
4. e2e.sh on a stack; mutations in scratchpad copies (ranking tiers, regex
   escape, offset/next boundary, documents only on page 0, chunk scan vs
   documents); qa-pilot audit; F11 evidence; PROGRESS.
Not pushed: every commit since 3a69bc5's successors after 03ba84f/5183dcf
(see `git log origin/main..`); the human approves each push.
