# Test Plan: F6-client-search
> Source: `feature_list.json` F6; docs/brief.pdf ("NevisWealth" finds
> john.doe@neviswealth.com); DECISIONS.md "Client search is lexical",
> "`/search` returns one typed list"; ARCHITECTURE.md "Request flows"
> (`GET /search?q=` steps 1-2, 6), "Errors", "Configuration". Depth:
> standard. Date: 2026-12-18.

## Behaviour

`GET /search?q=` returns a JSON array. F6 fills it with client hits only.
`q` is required; missing, empty or whitespace-only gives 400. `q` is split
on runs of whitespace. Every word must match, case-insensitively and as a
substring, at least one of first name, last name, email or description.
Each word is escaped for `LIKE`: backslash first, then `%` and `_`, with an
explicit `ESCAPE '\'`. At most `app.search.client-limit` (10) clients come
back, ordered by last name, first name, id. Each hit is
`{"type": "client", <the client's fields>, "matched_fields": [...]}`. The
fields that at least one word matched are listed in the order first_name,
last_name, email, description.

## Assumptions

- The client's fields sit at the item's top level, next to `type` and
  `matched_fields`. The client is not nested under a key. This matches the
  feature note "each item has type: client and the client's fields".
- `matched_fields` lists a field when any word matches it. It does not
  require every word to match that field.
- No match gives 200 with `[]`.

## Scenarios

| ID | Scenario | Priority | Level | Defect it catches |
| --- | --- | --- | --- | --- |
| U1 | escaping: `100%` → `100\%`, `a_b` → `a\_b`, `a\b` → `a\\b`, `\%` → `\\\%` | P1 | unit | wildcards left active; backslash escaped after `%`, doubling the escapes |
| U2 | splitting: `"  John \t\t NevisWealth  "` → `[John, NevisWealth]`; `"NevisWealth"` → one word | P1 | unit | empty words from leading or repeated whitespace (an empty pattern matches everything); tabs not treated as separators |
| S1 | "NevisWealth" returns only john.doe@neviswealth.com, as `type: client` with every client field and `matched_fields: ["email"]`; another client is not returned | P1 | integration | the brief's example broken; wrong item shape |
| S2 | "John NevisWealth" finds John; "John Smith" returns `[]` (John exists, Smith matches no one) | P1 | integration | words ORed instead of ANDed; q matched as one substring |
| S3 | "NEVISWEALTH" finds John; "MORNING" finds a client by description, with `matched_fields: ["description"]` | P1 | integration | case-sensitive `LIKE`; description not searched |
| S4 | "John" on john.doe@... (first name John) gives `matched_fields: ["first_name", "email"]` in that order | P2 | integration | only the first matching field reported; unstable field order |
| S5 | `%`, `_` and `\` match literally: "50%" finds "50% fee" but not "500 fee", and "%" alone finds only that client; "a_b" finds `a_b@x.com` but not `axb@x.com`; `\temp` finds `C:\temp` but not `temp` | P1 | integration | `LIKE` wildcards or escapes interpreted |
| S6 | 10 matching clients return 10, and 11 return the first 10, ordered by last name, first name, then id (two clients with equal names) | P1 | integration | cap off by one; cap missing; unstable order |
| S7 | `q` missing, `""`, `"   "` or `"\t"` gives 400 `ProblemDetail` | P1 | integration | 500 or every client returned for an empty pattern |
| S8 | a client with a null description is found by its name | P2 | integration | a NULL description making the whole OR NULL and dropping the row |
| L1 | the app context's `app.search.client-limit` is 10 | P2 | integration | a wrong default hidden by S6, which runs at the default |

S6 runs at the default limit of 10, so it tests the real cap, and L1 is
then redundant. L1 is dropped. S8 is folded into S1, where John has no
description.

## Out of scope

- Typo tolerance and ranking by relevance: DECISIONS.md rejects them
  (`pg_trgm` is a README next step).
- Document hits: F7 and F8.

## Not test-first, verified by running

- `scripts/e2e.sh` searches "NevisWealth" and expects the client it
  created (its email is at neviswealth.com).

## Review (plan-tests, 2026-12-18)

Added "%" alone to S5: if `%` were left unescaped, a query of just "%"
would return every client. The plan has no redundant scenarios once L1
and S8 are folded in.

## Audit (qa-pilot audit, 2026-12-18)

Report: `docs/qa/audit-report-F6.md`. Added: a client found by first name
alone ("bob") and by last name alone ("smyth"), lower case, with exact
`matched_fields`; `matched_fields` for a two-word query; the cap at 9, 10
and 11 in one parameterized test; fixed ids for the tied pair (larger
inserted first); `\u2003` among the blank values; `$.status` in the 400
bodies. Removed: a duplicate case check and a duplicate split test.
