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
# Crée le compte technique « gqs-analyse » dans SonarQube et un jeton pour lui : celui que GQS utilise (variable
# GQS_SONAR_TOKEN). Le compte n'est PAS administrateur : il peut seulement lancer des analyses et créer des projets.
# Le jeton administrateur de .env ne sert qu'à lancer ce script : ne jamais le donner à GQS.
# Le script peut être relancé : le compte est gardé, et un nouveau jeton remplace l'ancien (un jeton ne se relit pas).
# Le jeton est écrit seul sur la sortie standard, une seule fois ; les messages vont sur la sortie d'erreur.
# Jeton administrateur : variable SONAR_TOKEN, sinon ligne SONAR_TOKEN=… de infra/sonar/.env (User Token, `squ_`).
# Adresse : variable SONAR_URL, sinon http://localhost:9000.
# Usage : ./infra/sonar/creer-compte-gqs.sh
set -euo pipefail

LOGIN="gqs-analyse"
TOKEN_NAME="gqs"
SONAR_DIR="$(cd "$(dirname "$0")" && pwd)"
SONAR_URL="${SONAR_URL:-http://localhost:9000}"

fail() {
  echo "$1" >&2
  exit 1
}

# Renvoie le jeton administrateur, depuis l'environnement ou le fichier .env, et s'arrête s'il manque.
read_admin_token() {
  if [[ -n "${SONAR_TOKEN:-}" ]]; then
    printf '%s' "$SONAR_TOKEN"
    return
  fi
  local token=""
  if [[ -f "$SONAR_DIR/.env" ]]; then
    token="$(sed -n 's/^SONAR_TOKEN=//p' "$SONAR_DIR/.env" | head -1 | tr -d '\r[:space:]')"
  fi
  [[ -n "$token" ]] || fail "Jeton administrateur introuvable : définir SONAR_TOKEN, ou ajouter SONAR_TOKEN=… dans $SONAR_DIR/.env."
  printf '%s' "$token"
}

# Traduit un code HTTP d'échec de l'API Sonar en un message clair.
sonar_error_message() {
  local status="$1" body="$2"
  case "$status" in
    000) echo "SonarQube injoignable sur $SONAR_URL. Est-il démarré (demarrer-sonar) ?" ;;
    401) echo "Jeton administrateur refusé : il est faux ou expiré." ;;
    403) echo "Droit d'administration manquant : utiliser un jeton de type User Token d'un administrateur." ;;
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

# Le résultat est lu d'abord : une erreur de l'API arrête le script, au lieu d'être prise pour « compte absent ».
users="$(sonar_api GET api/users/search "q=$LOGIN")"
if ! grep -q "\"login\":\"$LOGIN\"" <<<"$users"; then
  # Mot de passe tiré au hasard et jeté : le compte ne sert qu'avec son jeton.
  password="Gqs-$(head -c 24 /dev/urandom | od -An -tx1 | tr -d ' \n')-A1"
  sonar_api POST api/users/create "login=$LOGIN" "name=GQS analyse" "password=$password" >/dev/null
  echo "Compte $LOGIN créé." >&2
fi

# « scan » : lancer des analyses ; « provisioning » : créer des projets. Pas d'administration.
sonar_api POST api/permissions/add_user "login=$LOGIN" "permission=scan" >/dev/null
sonar_api POST api/permissions/add_user "login=$LOGIN" "permission=provisioning" >/dev/null

tokens="$(sonar_api GET api/user_tokens/search "login=$LOGIN")"
if grep -q "\"name\":\"$TOKEN_NAME\"" <<<"$tokens"; then
  sonar_api POST api/user_tokens/revoke "login=$LOGIN" "name=$TOKEN_NAME" >/dev/null
fi
generated="$(sonar_api POST api/user_tokens/generate "login=$LOGIN" "name=$TOKEN_NAME" "type=USER_TOKEN")"
gqs_token="$(sed -n 's/.*"token":"\([^"]*\)".*/\1/p' <<<"$generated")"
[[ -n "$gqs_token" ]] || fail "SonarQube n'a pas renvoyé de jeton."

echo "Compte $LOGIN prêt (analyse et création de projets, sans administration)." >&2
echo "Jeton ci-dessous, affiché une seule fois : le mettre dans la variable GQS_SONAR_TOKEN." >&2
printf '%s\n' "$gqs_token"
