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

# Crée ou met à jour la barrière qualité « GQS » dans SonarQube, puis en fait la barrière par défaut.
# Les seuils viennent de barriere-gqs.conditions. Le script peut être relancé : le résultat est le même.
# Jeton : variable d'environnement SONAR_TOKEN, sinon ligne SONAR_TOKEN=… de infra/sonar/.env.
# Adresse : variable SONAR_URL, sinon http://localhost:9000.
# Usage : ./infra/sonar/creer-barriere-gqs.sh
set -euo pipefail

GATE_NAME="GQS"
SONAR_DIR="$(cd "$(dirname "$0")" && pwd)"
CONDITIONS_FILE="$SONAR_DIR/barriere-gqs.conditions"
SONAR_URL="${SONAR_URL:-http://localhost:9000}"

fail() {
  echo "$1" >&2
  exit 1
}

# Renvoie le jeton Sonar, depuis l'environnement ou le fichier .env, et s'arrête s'il manque.
read_sonar_token() {
  if [[ -n "${SONAR_TOKEN:-}" ]]; then
    printf '%s' "$SONAR_TOKEN"
    return
  fi
  local token=""
  if [[ -f "$SONAR_DIR/.env" ]]; then
    token="$(sed -n 's/^SONAR_TOKEN=//p' "$SONAR_DIR/.env" | head -1 | tr -d '\r[:space:]')"
  fi
  [[ -n "$token" ]] || fail "Jeton Sonar introuvable : définir SONAR_TOKEN, ou ajouter SONAR_TOKEN=… dans $SONAR_DIR/.env."
  printf '%s' "$token"
}

# Traduit un code HTTP d'échec de l'API Sonar en un message clair.
sonar_error_message() {
  local status="$1" body="$2"
  case "$status" in
    000) echo "SonarQube injoignable sur $SONAR_URL. Est-il démarré (demarrer-sonar) ?" ;;
    401) echo "Jeton Sonar refusé : il est faux ou expiré." ;;
    403) echo "Droit « Administer Quality Gates » manquant : utiliser un jeton de type User Token d'un administrateur." ;;
    *) echo "Erreur SonarQube $status : $body" ;;
  esac
}

# Appelle l'API Sonar et écrit la réponse ; « sonar_api GET|POST chemin [clé=valeur…] ».
# Le jeton passe par un fichier de configuration curl lu sur l'entrée standard, jamais en argument.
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

# Écrit les conditions du fichier de seuils, une par ligne : « métrique opérateur seuil ».
read_gate_conditions() {
  grep -v '^[[:space:]]*#' "$CONDITIONS_FILE" | grep '[^[:space:]]' | tr -d '\r' || true
}

# Vérifie toutes les conditions avant de toucher au serveur, pour ne jamais laisser une barrière à moitié faite.
assert_gate_conditions_valid() {
  local known_metrics metric op error extra
  known_metrics="$(sonar_api GET api/metrics/search ps=500 | grep -o '"key":"[^"]*"' | cut -d'"' -f4)"
  while read -r metric op error extra; do
    [[ -n "$error" ]] && [[ -z "$extra" ]] ||
      fail "Ligne invalide dans $CONDITIONS_FILE : « $metric $op $error $extra » (attendu : métrique opérateur seuil)."
    grep -qx "$metric" <<<"$known_metrics" || fail "Métrique inconnue de SonarQube : $metric."
    [[ "$op" =~ ^(GT|LT)$ ]] || fail "Opérateur invalide pour $metric : $op (GT ou LT)."
    [[ "$error" =~ ^[0-9]+(\.[0-9]+)?$ ]] || fail "Seuil invalide pour $metric : $error."
  done <<<"$CONDITIONS"
}

# Renvoie 0 si la barrière qualité de ce nom existe déjà.
gate_exists() {
  local gates
  gates="$(sonar_api GET api/qualitygates/list)"
  grep -q "\"name\":\"$GATE_NAME\"" <<<"$gates"
}

# Écrit les identifiants des conditions actuelles de la barrière, un par ligne.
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
echo "Barrière « $GATE_NAME » prête, par défaut, avec $count conditions."
