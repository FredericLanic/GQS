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
# Cleans up SonarQube: the projects created by GQS (key "gqs:owner:repo") that have not been analysed for a long time.
# Without --delete, the script only SHOWS what it would delete. The other Sonar projects are never touched,
# and a GQS project that was never analysed is shown but kept.
# Deleting a project erases its history and the hotspots already reviewed; GQS creates it again at the next analysis.
# Do not run with --delete while "gqs analyse" or "gqs process" is running.
# Administrator token: SONAR_TOKEN variable, otherwise the SONAR_TOKEN=… line of infra/sonar/.env (User Token, `squ_`).
# The gqs-analyse account cannot delete anything, and this script does not change its permissions.
# Address: SONAR_URL variable, otherwise http://localhost:9000.
# Usage: ./infra/sonar/clean-gqs-projects.sh [--days 90] [--delete]
set -euo pipefail
# Without this, [a-z] also accepts uppercase letters in some languages.
export LC_ALL=C

SONAR_DIR="$(cd "$(dirname "$0")" && pwd)"
SONAR_URL="${SONAR_URL:-http://localhost:9000}"
# The exact key GQS gives to a repository: the Sonar search finds "gqs:" anywhere in the name.
GQS_KEY='gqs:[a-z0-9-]+:[a-z0-9._-]+'
PAGE_SIZE=500

fail() {
  echo "$1" >&2
  exit 1
}

# Returns the administrator token, from the environment or the .env file, and stops if it is missing.
read_admin_token() {
  if [[ -n "${SONAR_TOKEN:-}" ]]; then
    printf '%s' "$SONAR_TOKEN"
    return
  fi
  local token=""
  if [[ -f "$SONAR_DIR/.env" ]]; then
    token="$(sed -n 's/^SONAR_TOKEN=//p' "$SONAR_DIR/.env" | head -1 | tr -d '\r[:space:]')"
  fi
  [[ -n "$token" ]] || fail "Administrator token not found: set SONAR_TOKEN, or add SONAR_TOKEN=… to $SONAR_DIR/.env."
  printf '%s' "$token"
}

# Turns a failed HTTP code of the Sonar API into a clear message.
sonar_error_message() {
  local status="$1" body="$2"
  case "$status" in
    000) echo "SonarQube cannot be reached at $SONAR_URL. Is it started (start-sonar)?" ;;
    401) echo "Administrator token refused: it is wrong or expired." ;;
    403) echo "Administration permission missing: use a User Token of an administrator." ;;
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
  response="$(printf 'user = "%s:"\n' "$ADMIN_TOKEN" |
    curl -s -K - -w '\n%{http_code}' "${args[@]}" "$SONAR_URL/$path" || true)"
  status="${response##*$'\n'}"
  body="${response%$'\n'*}"
  if [[ "$status" = "000" ]] || [[ "$status" -ge 300 ]]; then
    fail "$(sonar_error_message "$status" "$body")"
  fi
  printf '%s' "$body"
}

# Prints the date (YYYY-MM-DD) N days ago; "date" does not have the same options on Linux and on Mac.
days_ago() {
  date -d "$1 days ago" +%F 2>/dev/null || date -v "-$1d" +%F
}

# Prints the GQS projects found, one per line: "key last-analysis-date"; "list_projects [key=value…]".
list_projects() {
  local page=1 answer total
  while :; do
    answer="$(sonar_api GET api/projects/search "q=gqs:" "ps=$PAGE_SIZE" "p=$page" "$@")" || exit 1
    total="$(sed -n 's/^{"paging":{[^}]*"total":\([0-9]*\).*/\1/p' <<<"$answer")"
    [[ -n "$total" ]] || fail "Unexpected SonarQube answer: the project list cannot be read."
    # One project per line; inside a name, quotes are preceded by a backslash: no confusion.
    awk '{ gsub(/\{"key":/, "\n{\"key\":"); print }' <<<"$answer" |
      sed -nE "s/^\{\"key\":\"($GQS_KEY)\",(.*\"lastAnalysisDate\":\"([0-9-]{10}))?.*/\1 \3/p"
    ((page * PAGE_SIZE < total)) || break
    page=$((page + 1))
  done
}

# Prints a title with the number of projects, then the projects.
show_projects() {
  local title="$1" projects="$2"
  echo "$title: $(grep -c . <<<"$projects" || true)"
  awk 'NF { print "  " $1 (NF > 1 ? " " $2 : "") }' <<<"$projects"
}

days=90
delete=false
while [[ $# -gt 0 ]]; do
  case "$1" in
    --days) days="${2:-}"; shift 2 || fail "--days expects a number of days." ;;
    --delete) delete=true; shift ;;
    *) fail "Unknown option: $1. Usage: $0 [--days 90] [--delete]" ;;
  esac
done
[[ "$days" =~ ^[1-9][0-9]{0,3}$ ]] || fail "--days expects a number from 1 to 9999."

ADMIN_TOKEN="$(read_admin_token)"
limit="$(days_ago "$days")"

# The date is checked again here: if Sonar ignored the filter, every project would be deleted.
old="$(list_projects "analyzedBefore=$limit" | awk -v limit="$limit" 'NF > 1 && $2 < limit')"
never="$(list_projects "onProvisionedOnly=true")"
show_projects "GQS projects not analysed since $limit ($days days)" "$old"
show_projects "GQS projects never analysed, kept" "$never"

if [[ -z "$old" ]]; then
  echo "Nothing to delete."
elif [[ "$delete" = false ]]; then
  echo "Nothing was deleted. To delete the projects not analysed since $limit, add --delete."
else
  while read -r key _; do
    sonar_api POST api/projects/delete "project=$key" >/dev/null
    echo "Deleted: $key"
  done <<<"$old"
fi
