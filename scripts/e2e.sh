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
trap 'rm -f "$BODY_FILE"' EXIT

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

status=$(post /clients "{\"first_name\": \"John\", \"last_name\": \"Doe\", \"email\": \"${EMAIL^^}\"}")
expect "duplicate email in another letter case" 409 "$status"

status=$(post /clients '{"first_name": "John", "last_name": "Doe", "email": "not-an-email"}')
expect "invalid email" 400 "$status"

echo "e2e: all steps passed against $BASE_URL"
