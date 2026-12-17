#!/usr/bin/env bash
# Startet die echte docker-compose.yml mit Testwerten und prüft Health, Login-Seite und Manifest.
# Läuft in der Pipeline und lokal: scripts/smoke-test.sh
set -euo pipefail

project=questlog-smoke
export QUESTLOG_DB_PASSWORD=smoke-db
export QUESTLOG_USERNAME=smoke
export QUESTLOG_PASSWORD=smoke
export QUESTLOG_REMEMBER_ME_KEY=smoke-key
export QUESTLOG_READLATER_TOKEN=smoke-token

compose() { docker compose -p "$project" -f docker-compose.yml "$@"; }

cleanup() {
  if [[ $? -ne 0 ]]; then compose logs app; fi
  compose down -v --remove-orphans
}
trap cleanup EXIT

compose up -d --build --wait --wait-timeout 180

# Die Compose-Datei veröffentlicht keine Ports (das übernimmt Coolify), daher prüft ein
# curl-Container im selben Netzwerk.
check() {
  local path=$1 expected=$2
  docker run --rm --network "${project}_default" curlimages/curl:latest \
    -fsS "http://app:8080${path}" | grep -q -- "$expected"
  echo "ok  ${path}"
}

check /actuator/health '"UP"'
check /login 'name="password"'
check /manifest.webmanifest '"short_name": "Questlog"'

# Read Later: ohne Token abgewiesen, mit Token gespeichert (Migration und Filterkette laufen).
post() {
  docker run --rm --network "${project}_default" curlimages/curl:latest \
    -sS -o /dev/null -w '%{http_code}' -X POST "http://app:8080/api/readlater" \
    -H 'Content-Type: application/json' "$@" -d '{"url":"https://example.org/smoke"}'
}
[[ $(post) == 401 ]] && echo "ok  /api/readlater ohne Token: 401"
[[ $(post -H 'Authorization: Bearer smoke-token') == 201 ]] && echo "ok  /api/readlater mit Token: 201"
