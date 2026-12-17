#!/usr/bin/env bash
# Standard bootstrap: install dependencies, run baseline verification, print
# the start command. Must work on a fresh clone. (ENV-03)

set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT_DIR"

INSTALL_CMD=(./gradlew assemble --console=plain)
VERIFY_CMD=(./gradlew check --console=plain)
START_CMD=(docker compose up --build)

fail() {
  echo "ERROR: $1" >&2
  echo "WHY:   $2" >&2
  echo "FIX:   $3" >&2
  exit 1
}

echo "==> Working directory: $PWD"

echo "==> Checking prerequisites"
command -v java >/dev/null 2>&1 || fail \
  "no java on PATH" \
  "Gradle needs a JDK 17 or newer to run; it then downloads JDK 21 for the build itself" \
  "install any JDK 17+ and re-run ./init.sh"
command -v python3 >/dev/null 2>&1 || fail \
  "no python3 on PATH" \
  "./gradlew check runs scripts/check-feature-list.py" \
  "install Python 3 and re-run ./init.sh"
docker info >/dev/null 2>&1 || fail \
  "Docker is not running" \
  "integration tests start Postgres with pgvector through Testcontainers, and dev uses docker compose" \
  "start Docker and re-run ./init.sh"

echo "==> Installing dependencies"
"${INSTALL_CMD[@]}" || fail \
  "dependency install failed" \
  "nothing else can be trusted until the environment installs cleanly" \
  "check the runtime version pin and the lockfile, then re-run ./init.sh"

echo "==> Running baseline verification"
"${VERIFY_CMD[@]}" || fail \
  "baseline verification failed" \
  "new work must not be stacked on a broken starting state" \
  "fix the failing check first; do not start a feature until ./init.sh passes"

echo "==> Start command"
echo "    ${START_CMD[*]}"

if [ "${RUN_START_COMMAND:-0}" = "1" ]; then
  exec "${START_CMD[@]}"
fi
