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

# Démarre le serveur SonarQube local de GQS et attend qu'il soit prêt.
# Usage : ./infra/sonar/demarrer-sonar.sh
# Sous Linux, SonarQube demande au préalable : sudo sysctl -w vm.max_map_count=524288
set -euo pipefail

SONAR_DIR="$(cd "$(dirname "$0")" && pwd)"
ENV_FILE="$SONAR_DIR/.env"
STATUS_URL="http://localhost:9000/api/system/status"
TIMEOUT_SECONDS=300

# Crée .env depuis le modèle, avec un mot de passe de base tiré au hasard.
create_env_file() {
  local password
  # Une source finie : avec pipefail, « tr </dev/urandom | head » échoue (tube coupé).
  password="$(head -c 48 /dev/urandom | base64 | LC_ALL=C tr -dc 'A-Za-z0-9')"
  password="${password:0:32}"
  sed "s/^SONAR_DB_PASSWORD=.*/SONAR_DB_PASSWORD=$password/" "$SONAR_DIR/.env.example" >"$ENV_FILE"
  echo "Fichier .env créé avec un mot de passe aléatoire."
}

# Attend que le serveur réponde UP, ou s'arrête en erreur après le délai.
wait_sonar_up() {
  local elapsed=0 status
  while [[ "$elapsed" -lt "$TIMEOUT_SECONDS" ]]; do
    status="$(curl -sf "$STATUS_URL" || true)"
    if grep -q '"status":"UP"' <<<"$status"; then
      sed -n 's/.*"version":"\([^"]*\)".*/\1/p' <<<"$status"
      return 0
    fi
    sleep 5
    elapsed=$((elapsed + 5))
  done
  echo "SonarQube n'est pas prêt après ${TIMEOUT_SECONDS} s. Voir : docker compose logs sonarqube" >&2
  return 1
}

if ! command -v docker >/dev/null 2>&1; then
  echo "Docker est introuvable. Installer Docker, puis relancer ce script." >&2
  exit 1
fi
[[ -f "$ENV_FILE" ]] || create_env_file

docker compose --project-directory "$SONAR_DIR" up -d

echo "Attente du démarrage de SonarQube (1 à 3 minutes)…"
version="$(wait_sonar_up)"
echo "SonarQube $version est prêt : http://localhost:9000"
