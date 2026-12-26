#!/usr/bin/env bash
# Copyright (C) 2026  Frédéric Lanic
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU Affero General Public License as published
# by the Free Software Foundation, either version 3 of the License, or
# any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
# GNU Affero General Public License for more details.
#
# You should have received a copy of the GNU Affero General Public License
# along with this program.  If not, see <https://www.gnu.org/licenses/>.

# Creates or updates the "GQS" quality gate in SonarQube, then makes it the default gate.
# The thresholds come from gqs-gate.conditions. The script can be run again: the result is the same.
# Token: SONAR_TOKEN environment variable, otherwise the SONAR_TOKEN=… line of infra/sonar/.env.
# Address: SONAR_URL variable, otherwise http://localhost:9000.
# Usage: ./infra/sonar/create-gqs-gate.sh
set -euo pipefail

GATE_NAME="GQS"
SONAR_DIR="$(cd "$(dirname "$0")" && pwd)"
CONDITIONS_FILE="$SONAR_DIR/gqs-gate.conditions"
SONAR_URL="${SONAR_URL:-http://localhost:9000}"

fail() {
  echo "$1" >&2
  exit 1
}

# Returns the Sonar token, from the environment or the .env file, and stops if it is missing.
read_sonar_token() {
  if [[ -n "${SONAR_TOKEN:-}" ]]; then
    printf '%s' "$SONAR_TOKEN"
    return
  fi
  local token=""
  if [[ -f "$SONAR_DIR/.env" ]]; then
    token="$(sed -n 's/^SONAR_TOKEN=//p' "$SONAR_DIR/.env" | head -1 | tr -d '\r[:space:]')"
  fi
  [[ -n "$token" ]] || fail "Sonar token not found: set SONAR_TOKEN, or add SONAR_TOKEN=… to $SONAR_DIR/.env."
  printf '%s' "$token"
}

# Turns a failed HTTP code of the Sonar API into a clear message.
sonar_error_message() {
  local status="$1" body="$2"
  case "$status" in
    000) echo "SonarQube cannot be reached at $SONAR_URL. Is it started (start-sonar)?" ;;
    401) echo "Sonar token refused: it is wrong or expired." ;;
    403) echo "'Administer Quality Gates' permission missing: use a User Token of an administrator." ;;
    *) echo "SonarQube error $status: $body" ;;
  esac
}

# Calls the Sonar API and prints the answer; "sonar_api GET|POST path [key=value…]".
# The token goes through a curl configuration file read on standard input, never as an argument.
sonar_api() {
  local method="$1" path="$2"
  shift 2
  local args=() param response status body
  for param in "$@"; do
    args+=(--data-urlencode "$param")
  done
  [[ "$method" = "GET" ]] && args+=(--get)
  response="$(printf 'user = "%s:"\n' "$TOKEN" |
    curl -s -K - -w '\n%{http_code}' "${args[@]}" "$SONAR_URL/$path" || true)"
  status="${response##*$'\n'}"
  body="${response%$'\n'*}"
  if [[ "$status" = "000" ]] || [[ "$status" -ge 300 ]]; then
    fail "$(sonar_error_message "$status" "$body")"
  fi
  printf '%s' "$body"
}

# Prints the conditions of the threshold file, one per line: "metric operator threshold".
read_gate_conditions() {
  grep -v '^[[:space:]]*#' "$CONDITIONS_FILE" | grep '[^[:space:]]' | tr -d '\r' || true
}

# Checks every condition before touching the server, so that a gate is never left half done.
assert_gate_conditions_valid() {
  local known_metrics metric op error extra
  known_metrics="$(sonar_api GET api/metrics/search ps=500 | grep -o '"key":"[^"]*"' | cut -d'"' -f4)"
  while read -r metric op error extra; do
    [[ -n "$error" ]] && [[ -z "$extra" ]] ||
      fail "Invalid line in $CONDITIONS_FILE: '$metric $op $error $extra' (expected: metric operator threshold)."
    grep -qx "$metric" <<<"$known_metrics" || fail "Metric unknown to SonarQube: $metric."
    [[ "$op" =~ ^(GT|LT)$ ]] || fail "Invalid operator for $metric: $op (GT or LT)."
    [[ "$error" =~ ^[0-9]+(\.[0-9]+)?$ ]] || fail "Invalid threshold for $metric: $error."
  done <<<"$CONDITIONS"
}

# Returns 0 if the quality gate of this name already exists.
gate_exists() {
  local gates
  gates="$(sonar_api GET api/qualitygates/list)"
  grep -q "\"name\":\"$GATE_NAME\"" <<<"$gates"
}

# Prints the identifiers of the current conditions of the gate, one per line.
current_condition_ids() {
  sonar_api GET api/qualitygates/show "name=$GATE_NAME" |
    sed -n 's/.*"conditions":\[\([^]]*\)\].*/\1/p' |
    grep -o '"id":"[^"]*"' | cut -d'"' -f4 || true
}

TOKEN="$(read_sonar_token)"
CONDITIONS="$(read_gate_conditions)"
assert_gate_conditions_valid

if gate_exists; then
  for id in $(current_condition_ids); do
    sonar_api POST api/qualitygates/delete_condition "id=$id" >/dev/null
  done
else
  sonar_api POST api/qualitygates/create "name=$GATE_NAME" >/dev/null
fi

count=0
while read -r metric op error; do
  sonar_api POST api/qualitygates/create_condition \
    "gateName=$GATE_NAME" "metric=$metric" "op=$op" "error=$error" >/dev/null
  count=$((count + 1))
done <<<"$CONDITIONS"

sonar_api POST api/qualitygates/set_as_default "name=$GATE_NAME" >/dev/null
echo "Gate '$GATE_NAME' ready, set as default, with $count conditions."
