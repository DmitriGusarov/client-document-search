#!/usr/bin/env bash
# Golden journey against a running stack, local or the demo. Each feature that
# changes the API extends it (docs/TESTING.md).
# Usage: ./scripts/e2e.sh <base-url> [access-key]

set -euo pipefail

BASE_URL="${1:?usage: ./scripts/e2e.sh <base-url> [access-key]}"
ACCESS_KEY="${2:-}"
HEADERS=(-H "Content-Type: application/json")
if [ -n "$ACCESS_KEY" ]; then
  HEADERS+=(-H "X-API-Key: $ACCESS_KEY")
fi

BODY_FILE="$(mktemp)"
HEADER_FILE="$(mktemp)"
trap 'rm -f "$BODY_FILE" "$HEADER_FILE"' EXIT

fail() {
  echo "ERROR: $1" >&2
  echo "WHY:   $2" >&2
  echo "FIX:   $3" >&2
  echo "BODY:  $(cat "$BODY_FILE")" >&2
  exit 1
}

# post <path> <json> prints the HTTP status; the body goes to $BODY_FILE.
post() {
  curl -sS -o "$BODY_FILE" -w '%{http_code}' -X POST "${HEADERS[@]}" -d "$2" "$BASE_URL$1"
}

expect() { # <step> <expected-status> <actual-status>
  if [ "$3" != "$2" ]; then
    fail "$1: expected HTTP $2, got $3" \
      "the golden journey must behave as ARCHITECTURE.md describes" \
      "check the app logs (docker compose logs app) and the test for this case"
  fi
  echo "ok   $1 ($3)"
}

if [ -n "$ACCESS_KEY" ]; then
  status=$(curl -sS -o "$BODY_FILE" -w '%{http_code}' -X POST -H "Content-Type: application/json" \
    -d '{"first_name": "John", "last_name": "Doe", "email": "no-key@neviswealth.com"}' \
    "$BASE_URL/clients")
  expect "request without the access key" 401 "$status"
fi

# A unique email per run, so the journey works against a database with data.
EMAIL="e2e-$(date +%s)-$RANDOM@neviswealth.com"

status=$(post /clients "{\"first_name\": \"John\", \"last_name\": \"Doe\", \"email\": \"$EMAIL\"}")
expect "create client" 201 "$status"
grep -q "\"email\":\"$EMAIL\"" "$BODY_FILE" || fail \
  "create client: the response does not echo the email" \
  "the created client is returned in snake_case with the email as sent" \
  "compare the body with the Client schema in ARCHITECTURE.md"
CLIENT_ID=$(grep -o '"id":"[^"]*"' "$BODY_FILE" | head -1 | cut -d'"' -f4)

status=$(post /clients "{\"first_name\": \"John\", \"last_name\": \"Doe\", \"email\": \"${EMAIL^^}\"}")
expect "duplicate email in another letter case" 409 "$status"

status=$(post /clients '{"first_name": "John", "last_name": "Doe", "email": "not-an-email"}')
expect "invalid email" 400 "$status"

# Documents need a real OpenAI key on the server: without one this step gets 503.
# A word unique to this run: the bill's invoice number and a client search term.
RUN_WORD="${EMAIL%%@*}"
INVOICE="INV-${RUN_WORD#e2e-}"
BILL="{\"title\": \"Electricity bill March\", \"content\": \"ewz Elektrizitaetswerk der Stadt Zuerich\\nCustomer: John Doe, Seefeldstrasse 42, 8008 Zuerich\\nInvoice $INVOICE\\nBilling period: 1 March to 31 March\\nConsumption: 212 kWh\\nAmount due: CHF 68.40, payable by 30 April.\"}"
status=$(post "/clients/$CLIENT_ID/documents" "$BILL")
expect "add a document" 201 "$status"
DOCUMENT_ID=$(grep -o '"id":"[^"]*"' "$BODY_FILE" | head -1 | cut -d'"' -f4)
grep -q '"summary":"' "$BODY_FILE" || fail \
  "add a document: the response has no summary" \
  "with a working key the document is enriched with a summary, a type and tags" \
  "look for \"Enrichment failed\" in the app logs (docker compose logs app)"

status=$(post "/clients/00000000-0000-0000-0000-000000000000/documents" "$BILL")
expect "add a document to an unknown client" 404 "$status"

status=$(post "/clients/$CLIENT_ID/documents" '{"title": " ", "content": "Some text"}')
expect "add a document with a blank title" 400 "$status"

# The brief's client example: the domain of the email finds the client. The
# second word, unique to this run, keeps earlier runs' John Does from filling
# the cap of 10 and shows that every word must match.
status=$(curl -sS -D "$HEADER_FILE" -o "$BODY_FILE" -w '%{http_code}' "${HEADERS[@]}" \
  "$BASE_URL/search?q=NevisWealth%20$RUN_WORD")
expect "search clients for NevisWealth" 200 "$status"
grep -q "\"email\":\"$EMAIL\"" "$BODY_FILE" || fail \
  "search clients for NevisWealth: the client created above is not in the results" \
  "every word of q must match first name, last name, email or description" \
  "check the client search query in ClientRepository"
grep -qiE '^x-total-clients: 1[[:space:]]*$' "$HEADER_FILE" || fail \
  "search clients for NevisWealth: X-Total-Clients is not 1" \
  "only the client created above has this run's word, and every search reports its client total" \
  "check SearchController and the total in ClientRepository.search"

# Keyword search: the invoice number finds the bill added above.
status=$(curl -sS -o "$BODY_FILE" -w '%{http_code}' "${HEADERS[@]}" "$BASE_URL/search?q=$INVOICE")
expect "search documents for the invoice number" 200 "$status"
grep -q "\"type\":\"document\",\"id\":\"$DOCUMENT_ID\"" "$BODY_FILE" || fail \
  "search documents for the invoice number: the bill added above is not in the results" \
  "the keyword leg searches the document's tsv with websearch_to_tsquery" \
  "check DocumentRepository.keywordRanking and the tsv built on insert"

# The brief's document example: "address proof" finds a utility bill by meaning.
# The step checks behaviour, not a ranking: some electricity bill is among the
# documents and was found by the semantic leg. It need not be first (a better
# utility bill may lead), and it need not be this run's bill: every run adds the
# same bill, so on a long-lived database earlier runs' bills can fill the cap of
# 20 and push this one out.
status=$(curl -sS -D "$HEADER_FILE" -o "$BODY_FILE" -w '%{http_code}' "${HEADERS[@]}" "$BASE_URL/search?q=address%20proof")
expect "search documents for address proof" 200 "$status"
grep -qi '^x-search-mode:' "$HEADER_FILE" && fail \
  "search documents for address proof: the response says keyword-only" \
  "the query could not be embedded, so only the keyword leg ran" \
  "check that OPENAI_API_KEY is set in .env and the app log for the embedding error"
grep -o '"type":"document"[^}]*' "$BODY_FILE" \
  | grep '"title":"Electricity bill March"' | grep -q '"matched_by":\["semantic"' || fail \
  "search documents for address proof: no electricity bill was found by meaning" \
  "the semantic leg should find the bill; got: $(head -c 300 "$BODY_FILE")" \
  "check app.search.similarity-threshold against the scores in DECISIONS.md (F8)"

echo "e2e: all steps passed against $BASE_URL"
