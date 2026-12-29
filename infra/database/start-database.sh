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

# Starts the PostgreSQL database of GQS and waits until it accepts connections.
# Usage: ./infra/database/start-database.sh
set -euo pipefail

DATABASE_DIR="$(cd "$(dirname "$0")" && pwd)"
ENV_FILE="$DATABASE_DIR/.env"
VOLUME="gqs-database_postgresql"
TIMEOUT_SECONDS=120

# Creates .env from the template, with a random password, readable by its owner only.
create_env_file() {
  local password existing
  # The password is set when the volume is created: a new one would not open an existing database.
  existing="$(docker volume ls --quiet --filter "name=^${VOLUME}\$")"
  if [[ -n "$existing" ]]; then
    echo "$ENV_FILE is missing but the database already exists (volume $VOLUME)." >&2
    echo "Restore the .env file that holds its password." >&2
    return 1
  fi
  # A finite source: with pipefail, "tr </dev/urandom | head" fails (broken pipe).
  password="$(head -c 48 /dev/urandom | base64 | LC_ALL=C tr -dc 'A-Za-z0-9')"
  password="${password:0:32}"
  (umask 077 && sed "s/^GQS_DB_PASSWORD=.*/GQS_DB_PASSWORD=$password/" "$DATABASE_DIR/.env.example" >"$ENV_FILE")
  echo ".env file created with a random password."
}

if ! command -v docker >/dev/null 2>&1; then
  echo "Docker was not found. Install Docker, then run this script again." >&2
  exit 1
fi
[[ -f "$ENV_FILE" ]] || create_env_file
# The template value is public: it must never become the password.
if grep -q '^GQS_DB_PASSWORD=a-remplacer' "$ENV_FILE"; then
  echo "$ENV_FILE still holds the template password. Delete it, then run this script again." >&2
  exit 1
fi

docker compose --project-directory "$DATABASE_DIR" up -d --wait --wait-timeout "$TIMEOUT_SECONDS"
echo "The GQS database is ready on 127.0.0.1:5433."
