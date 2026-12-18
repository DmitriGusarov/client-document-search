#!/usr/bin/env bash
# Loads the demo data: posts the corpus clients and documents through the API,
# so documents go through the real pipeline (enrichment, chunks, embeddings).
# Needs python3 and an app with a real OpenAI key. Safe to re-run: a client
# that already exists (409) is skipped together with its documents. If a
# document fails, its client already exists, so a re-run would skip it: the
# error names the client id and the command for the remaining documents.
# Usage: ./scripts/seed.sh <base-url> [access-key]

set -euo pipefail

BASE_URL="${1:?usage: ./scripts/seed.sh <base-url> [access-key]}"
ACCESS_KEY="${2:-}"
CORPUS="$(dirname "$0")/../src/test/resources/fixtures/corpus.json"

exec python3 -I -u - "$BASE_URL" "$ACCESS_KEY" "$CORPUS" <<'PYTHON'
import json
import sys
import urllib.error
import urllib.request

base_url, access_key, corpus_path = sys.argv[1].rstrip("/"), sys.argv[2], sys.argv[3]

# Why a request failed, by status; anything else points at the app's log.
WHY = {
    401: ("the app has an access key and this request had none or a wrong one",
          "pass the access key as the second argument"),
    503: ("adding a document needs the app's OpenAI key, or OpenAI failed",
          "set OPENAI_API_KEY in the app's .env and restart it, or retry later"),
}


def fail(what, why, fix, body=None):
    print(f"ERROR: {what}\nWHY:   {why}\nFIX:   {fix}", file=sys.stderr)
    if body is not None:
        print(f"BODY:  {body}", file=sys.stderr)
    sys.exit(1)


def post(path, payload, what):
    """The status and the parsed body; fails loudly when the app cannot be reached."""
    request = urllib.request.Request(
        base_url + path,
        data=json.dumps(payload).encode(),
        headers={"Content-Type": "application/json"}
        | ({"X-API-Key": access_key} if access_key else {}),
        method="POST",
    )
    try:
        with urllib.request.urlopen(request, timeout=120) as response:
            return response.status, response.read().decode()
    except urllib.error.HTTPError as error:
        return error.code, error.read().decode(errors="replace")
    except (urllib.error.URLError, OSError) as error:
        fail(f"{what}: {error}", f"the app at {base_url} did not answer in time or at all",
             "check the URL and that the app is up (docker compose ps); a document that"
             " timed out may still have been stored")


def explain(status, default_why):
    return WHY.get(status, (default_why, "check the URL and the app log"))


with open(corpus_path, encoding="utf-8") as file:
    clients = json.load(file)["clients"]

added = skipped = 0
for client in clients:
    documents = client["documents"]
    fields = {key: value for key, value in client.items() if key != "documents"}
    name = f'{client["first_name"]} {client["last_name"]}'
    status, body = post("/clients", fields, f"create {name}")
    if status == 409:
        print(f"skip {name}: already exists, with its documents")
        skipped += 1
        continue
    if status != 201:
        why, fix = explain(status, "the corpus clients are valid, so the app is the problem")
        fail(f"create {name}: HTTP {status}", why, fix, body)
    print(f"ok   {name}")
    added += 1
    client_id = json.loads(body)["id"]
    for position, document in enumerate(documents):
        what = f'add "{document["title"]}" to {name}'
        status, body = post(f"/clients/{client_id}/documents", document, what)
        if status != 201:
            why, fix = explain(status, "the corpus documents are valid, so the app is the problem")
            fail(f"{what}: HTTP {status}",
                 f"{why}. The client {client_id} exists now, so a re-run skips it",
                 f"{fix}; then post the remaining {len(documents) - position} document(s) of"
                 f" corpus.json for {name} to {base_url}/clients/{client_id}/documents", body)
        print(f'ok   {name}: "{document["title"]}" ({json.loads(body)["document_type"]})')

print(f"seed: {added} clients added, {skipped} already there, against {base_url}")
PYTHON
