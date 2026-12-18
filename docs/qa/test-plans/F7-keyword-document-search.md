# Test Plan: F7-keyword-document-search
> Source: `feature_list.json` F7; DECISIONS.md "`/search` returns one typed
> list", "Hybrid document search in the first submission", "Client search
> details (F6)"; ARCHITECTURE.md "Request flows" (`GET /search?q=` steps 4,
> 5 and 6), "Data model" (`tsv`), "Configuration". Depth: standard. Date:
> 2026-12-18.

## Behaviour

`GET /search?q=` also returns documents found by full text, after the
clients. The keyword leg is `websearch_to_tsquery('english', q)` against
`documents.tsv`, ranked by `ts_rank_cd` (ties broken by id), with at most
`app.search.document-limit` (20) documents. A document hit is
`{"type": "document", "id", "client_id", "title", "document_type",
"summary", "created_at", "snippet", "matched_by": ["keyword"]}`. It has no
`content`. The snippet is a `ts_headline` excerpt of the content around the
matched words, without markup. A query with no lexemes (stop words or
punctuation only) finds no documents and is not an error.

## Assumptions

- No markup in the snippet. `ts_headline`'s default `<b>` tags split a
  token like `INV-2024-0117` into three tagged pieces, and HTML in a JSON
  API is the client's business. The excerpt still starts at the matched
  words.
- F7 has no candidate pool: the SQL limit is the document cap. F8 adds
  `app.search.keyword-candidates` (50), where it changes the RRF input.
- F7 search makes no model call. F8 adds the semantic leg.

## Scenarios

| ID | Scenario | Priority | Level | Defect it catches |
| --- | --- | --- | --- | --- |
| K1 | recorded corpus: "INV-2024-0117" returns only the bank statement as a document hit with every field (`created_at` equal to the stored value), `matched_by: ["keyword"]`, a snippet containing `INV-2024-0117` and no `<b>`, and no `content` key | P1 | integration | invoice number lost by the parser or the query function; full content leaked; wrong shape |
| K2 | recorded corpus: "proof of address" (only in the bill's tags) returns the electricity bill | P1 | integration | tags left out of the searched `tsv` |
| K3 | recorded corpus: "Bianchi" returns the client Marco Bianchi before his documents, and every document hit after every client hit | P1 | integration | documents mixed in among clients or placed before them |
| K4 | deterministic: "zeppelin" once in one title beats "zeppelin" once in other contents, and those get the smaller ids | P1 | integration | weights ignored by the ranking; ranking by id |
| K4b | deterministic: "zeppelin" twice in content beats once in content, the single matches holding the smaller ids | P2 | integration | ranking ignores how often the word occurs |
| K7 | deterministic: a long content gives a snippet under 400 characters containing the word | P1 | integration | the whole content returned as the snippet |
| K8 | deterministic, enrichment failing: the hit has `summary` and `document_type` as JSON null | P2 | integration | null fields dropped from the hit's shape |
| K5 | deterministic: 19, 20 and 21 documents with equal rank return 19, 20 and 20, ordered by id | P1 | integration | cap off by one, missing, or not applied; unstable order on ties |
| K6 | "the" and `"a" -or & \| ! (` return 200 with no document hit | P1 | integration | 500 from tsquery syntax or an empty query |
| L1 | the app context's `app.search.document-limit` is 20 | P2 | integration | a wrong default; K5 runs at the default, so a separate test is needed only if K5 overrides it, which it does not. Dropped, K5 covers it |

## Out of scope

- The semantic leg, RRF, `X-Search-Mode` and snippets of semantic hits:
  F8.
- Phrase and negation operators of `websearch_to_tsquery`: they are
  Postgres's behaviour, and K6 checks that the syntax cannot break the
  request.

## Not test-first, verified by running

- `scripts/e2e.sh` adds an invoice number unique to the run to the bill it
  posts, then searches that number and expects the document.

## Audit (qa-pilot audit, 2026-12-18)

Report: `docs/qa/audit-report-F7.md`. K4 moved from the recorded corpus to
deterministic documents where the word occurs once per document, with the
content-only matches holding smaller ids; K4b, K7 and K8 added; the corpus
is added only by the tests that read it; "%" dropped from K6.
`docs/TESTING.md` now allows deterministic mode for keyword tests that
need text the corpus lacks.
