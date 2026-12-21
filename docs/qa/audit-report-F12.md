# Audit report: F12-test-and-architecture-gaps tests

> qa-pilot audit, 2026-12-21. Scope: the tests changed for F12 (review
> findings 8, 11b-e, 14, 15): `architecture/ArchitectureTest`,
> `document/repository/DocumentRepositoryTest`,
> `search/SearchDocumentsTest`, `document/AddDocumentLimitTest`,
> `document/AddDocumentTest`, `client/service/ClientSearchServiceTest`,
> `search/SearchHybridTest.bindsTheSearchDefaults`. One reviewer
> (false-green, flakiness, conventions), then fixes and a re-run.

## Baseline

`./gradlew check` passed with 289 tests. Mutations in scratchpad copies:

- the review's four surviving architecture probes plus one more (a Spring
  type in a domain record) all fail `ArchitectureTest`;
- ef_search set session-wide, keyword order by id alone, the id tie-break
  reversed, one vector candidate fewer, ASCII-only splitting: all caught;
- with `bindsTheSearchDefaults` removed, 4 of 8 search defaults (vector
  candidates, chunk scan, RRF k, query budget) changed with every test
  green, so the test stays (`docs/TESTING.md`).

## Findings (verified against the code)

### Important

1. **ArchUnit rules could pass while selecting no classes.**
   `archunit.properties` had `failOnEmptyShould=false` from the init
   session. **Fixed:** set to `true`. It at once showed that
   `repositoriesOnlyFromOwnService` checked an empty `search.repository`
   package; the rule now names the domains with tables.

### Worth fixing

2. **The keyword order test still relied on random ids** in about one run
   in twelve. **Fixed:** the ids are fixed in the reverse of rank order
   with `TestDatabase.moveDocument`, now shared with `SearchDocumentsTest`.

### Dropped

- The connection-holding ef_search test: repository calls run on the
  calling thread, the pool size is read at runtime, held connections are
  closed in `finally`, and a short pool fails after Hikari's timeout.
- `moveDocument`: no ON DELETE, triggers or unique keys besides the
  primary key interfere; chunks move before the old row is deleted.
- ts_rank_cd ties, the 100,000-character request, the malformed-UUID
  call count, `\p{javaWhitespace}` against `strip()`: all hold.

## What's healthy

Every limit in the changed tests is now checked on both sides, and both
order tests build data where a wrong order is visible on every run.
