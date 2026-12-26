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
# Fait le ménage dans SonarQube : les projets créés par GQS (clé « gqs:auteur:depot ») sans analyse depuis longtemps.
# Sans --supprimer, le script MONTRE seulement ce qu'il supprimerait. Les autres projets de Sonar ne sont jamais touchés,
# et un projet GQS jamais analysé est montré mais gardé.
# Supprimer un projet efface son historique et les points sensibles déjà revus ; GQS le recrée à la prochaine analyse.
# Ne pas lancer avec --supprimer pendant « gqs analyse » ou « gqs process ».
# Jeton administrateur : variable SONAR_TOKEN, sinon ligne SONAR_TOKEN=… de infra/sonar/.env (User Token, `squ_`).
# Le compte gqs-analyse ne peut rien supprimer, et ce script ne change pas ses droits.
# Adresse : variable SONAR_URL, sinon http://localhost:9000.
# Usage : ./infra/sonar/menage-projets-gqs.sh [--jours 90] [--supprimer]
set -euo pipefail
# Sans cela, [a-z] accepte aussi des majuscules dans certaines langues.
export LC_ALL=C

SONAR_DIR="$(cd "$(dirname "$0")" && pwd)"
SONAR_URL="${SONAR_URL:-http://localhost:9000}"
# La clé exacte que GQS donne à un dépôt : la recherche de Sonar, elle, trouve « gqs: » n'importe où dans le nom.
GQS_KEY='gqs:[a-z0-9-]+:[a-z0-9._-]+'
PAGE_SIZE=500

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

# Écrit la date (AAAA-MM-JJ) d'il y a N jours ; « date » n'a pas les mêmes options sur Linux et sur Mac.
days_ago() {
  date -d "$1 days ago" +%F 2>/dev/null || date -v "-$1d" +%F
}

# Écrit les projets de GQS trouvés, un par ligne : « clé date-de-dernière-analyse » ; « list_projects [clé=valeur…] ».
list_projects() {
  local page=1 answer total
  while :; do
    answer="$(sonar_api GET api/projects/search "q=gqs:" "ps=$PAGE_SIZE" "p=$page" "$@")" || exit 1
    total="$(sed -n 's/^{"paging":{[^}]*"total":\([0-9]*\).*/\1/p' <<<"$answer")"
    [[ -n "$total" ]] || fail "Réponse de SonarQube inattendue : liste des projets illisible."
    # Un projet par ligne ; dans un nom, les guillemets sont précédés d'une barre oblique inverse : pas de confusion.
    awk '{ gsub(/\{"key":/, "\n{\"key\":"); print }' <<<"$answer" |
      sed -nE "s/^\{\"key\":\"($GQS_KEY)\",(.*\"lastAnalysisDate\":\"([0-9-]{10}))?.*/\1 \3/p"
    ((page * PAGE_SIZE < total)) || break
    page=$((page + 1))
  done
}

# Écrit un titre avec le nombre de projets, puis les projets.
show_projects() {
  local title="$1" projects="$2"
  echo "$title : $(grep -c . <<<"$projects" || true)"
  awk 'NF { print "  " $1 (NF > 1 ? " " $2 : "") }' <<<"$projects"
}

days=90
delete=false
while [[ $# -gt 0 ]]; do
  case "$1" in
    --jours) days="${2:-}"; shift 2 || fail "--jours attend un nombre de jours." ;;
    --supprimer) delete=true; shift ;;
    *) fail "Option inconnue : $1. Usage : $0 [--jours 90] [--supprimer]" ;;
  esac
done
[[ "$days" =~ ^[1-9][0-9]{0,3}$ ]] || fail "--jours attend un nombre de 1 à 9999."

ADMIN_TOKEN="$(read_admin_token)"
limit="$(days_ago "$days")"

# La date est revérifiée ici : si Sonar ignorait le filtre, tous les projets seraient supprimés.
old="$(list_projects "analyzedBefore=$limit" | awk -v limit="$limit" 'NF > 1 && $2 < limit')"
never="$(list_projects "onProvisionedOnly=true")"
show_projects "Projets GQS sans analyse depuis le $limit ($days jours)" "$old"
show_projects "Projets GQS jamais analysés, gardés" "$never"

if [[ -z "$old" ]]; then
  echo "Rien à supprimer."
elif [[ "$delete" = false ]]; then
  echo "Rien n'a été supprimé. Pour supprimer les projets sans analyse depuis le $limit : ajouter --supprimer."
else
  while read -r key _; do
    sonar_api POST api/projects/delete "project=$key" >/dev/null
    echo "Supprimé : $key"
  done <<<"$old"
fi
