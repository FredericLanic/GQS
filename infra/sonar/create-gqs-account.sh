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
# Creates the technical account "gqs-analyse" in SonarQube and a token for it: the one GQS uses (GQS_SONAR_TOKEN
# variable). The account is NOT an administrator: it can only run analyses and create projects.
# The administrator token of .env is only used to run this script: never give it to GQS.
# The script can be run again: the account is kept, and a new token replaces the old one (a token cannot be read again).
# The token is printed alone on standard output, only once; messages go to standard error.
# Administrator token: SONAR_TOKEN variable, otherwise the SONAR_TOKEN=… line of infra/sonar/.env (User Token, `squ_`).
# Address: SONAR_URL variable, otherwise http://localhost:9000.
# Usage: ./infra/sonar/create-gqs-account.sh
set -euo pipefail

LOGIN="gqs-analyse"
TOKEN_NAME="gqs"
SONAR_DIR="$(cd "$(dirname "$0")" && pwd)"
SONAR_URL="${SONAR_URL:-http://localhost:9000}"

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

ADMIN_TOKEN="$(read_admin_token)"

# The result is read first: an API error stops the script, instead of being taken for "no such account".
users="$(sonar_api GET api/users/search "q=$LOGIN")"
if ! grep -q "\"login\":\"$LOGIN\"" <<<"$users"; then
  # Random password, thrown away: the account is only used with its token.
  password="Gqs-$(head -c 24 /dev/urandom | od -An -tx1 | tr -d ' \n')-A1"
  sonar_api POST api/users/create "login=$LOGIN" "name=GQS analyse" "password=$password" >/dev/null
  echo "Account $LOGIN created." >&2
fi

# "scan": run analyses; "provisioning": create projects. No administration.
sonar_api POST api/permissions/add_user "login=$LOGIN" "permission=scan" >/dev/null
sonar_api POST api/permissions/add_user "login=$LOGIN" "permission=provisioning" >/dev/null

tokens="$(sonar_api GET api/user_tokens/search "login=$LOGIN")"
if grep -q "\"name\":\"$TOKEN_NAME\"" <<<"$tokens"; then
  sonar_api POST api/user_tokens/revoke "login=$LOGIN" "name=$TOKEN_NAME" >/dev/null
fi
generated="$(sonar_api POST api/user_tokens/generate "login=$LOGIN" "name=$TOKEN_NAME" "type=USER_TOKEN")"
gqs_token="$(sed -n 's/.*"token":"\([^"]*\)".*/\1/p' <<<"$generated")"
[[ -n "$gqs_token" ]] || fail "SonarQube did not return a token."

echo "Account $LOGIN ready (analysis and project creation, no administration)." >&2
echo "Token below, shown only once: put it in the GQS_SONAR_TOKEN variable." >&2
printf '%s\n' "$gqs_token"
