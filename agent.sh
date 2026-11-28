#!/usr/bin/env bash
# Project control script (Linux/macOS). Windows equivalent: agent.cmd
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"

usage() {
  cat <<'USAGE'
Usage: ./agent.sh <doctor|sync|test|dev>
  doctor  Check gentle-ai, Gradle and Node toolchains
  sync    Sync Engram memory into .engram/
  test    Run shared, Android unit and edge test suites
  dev     Start the edge gateway locally (reads keys from .env)
USAGE
  exit 1
}

case "${1:-}" in
  doctor) gentle-ai doctor && "$ROOT/gradlew" -p "$ROOT" --version && node --version ;;
  sync) engram sync ;;
  test)
    "$ROOT/gradlew" -p "$ROOT" :shared:jvmTest :androidApp:testDebugUnitTest --console=plain
    (cd "$ROOT/edge" && npm test)
    ;;
  dev) cd "$ROOT/edge" && npx wrangler dev --env-file "$ROOT/.env" ;;
  *) usage ;;
esac
