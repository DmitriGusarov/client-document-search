# Audit report: T13-final-review tests

> qa-pilot audit, 2026-12-22. Scope: the six tests added for the final
> review's findings 5 and 6: three ranking tests in `search/SearchClientsTest`,
> `search/SearchHybridTest.findsAShortDocumentBehindALongOne...`,
> `document/repository/DocumentRepositoryTest.keepsADocumentByItsBestChunk...`
> and `common/MalformedQueryStringTest`. Two reviewers (false-green;
> flakiness, cost and conventions), then fixes and a re-run.

## Baseline

At `f220c6a`, on a clean clone: the four classes and `AccessKeyFilterTest`,
85 tests, 0 failed, 58 s. `MalformedQueryStringTest` starts no container of
its own: it reuses the context of `AccessKeyFilterTest`. Before the audit
the five mutations of finding 6 failed exactly the five new ranking tests,
and the malformed query returned 500 without its handler.

## Findings (verified against the code)

No Critical or Important finding held.

### Worth fixing

1. **`keepsADocumentByItsBestChunk...` relied on random ids** for one wrong
   implementation: candidates ordered by id alone passed in about half the
   runs. **Fixed:** fixed ids, the expected document with the larger one.
2. **The 400's text said "query string"** for every
   `InvalidParameterException`, which Tomcat also throws for other unreadable
   parameters. **Fixed:** "The request parameters cannot be read."
3. **A comment said that MockMvc does not decode the query string.** It
   does, without Tomcat's parser. **Fixed.**
4. **`docs/TESTING.md` said a changed chunk scan leaves every other test
   green.** A scan of 50 now fails the new hybrid test. **Fixed:** it says
   so, and that a small step (499) fails only the pin.

### Dropped

- "An index scan returns at most ef_search (100) rows, so a 150-chunk
  document could hide others" (reported as Important): pgvector 1.0.0
  defaults `hnsw.iterative_scan` to `strict_order` (`SHOW` on the pinned
  image), and the final review measured 500 rows through the forced index
  at ef_search 100.
- The 60-chunk setup appears in two test classes: they test different
  levels, and a shared helper would save a few lines only.

## After the fixes

`./gradlew check`: exit 0, 295 tests, 0 failed. With candidates ordered by
id alone and a chunk scan of 499, the full suite fails exactly two tests:
`keepsADocumentByItsBestChunk...` and `bindsTheSearchDefaults`.

## What's healthy

In each ranking test a scoring tie puts the wrong client first by name, so
a lost rule is visible on every run. No new test adds a Spring context.
