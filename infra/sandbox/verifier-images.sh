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

# Rappel : pour chaque image de base du Dockerfile (Java LTS 17, 21, 25), dit si une nouvelle empreinte existe
# pour le même tag. Ne modifie rien : lecture seule (aucune image téléchargée). Dependabot ne suit pas ces images (D26).
# Usage : ./infra/sandbox/verifier-images.sh
# Code de sortie : 0 tout est à jour, 1 au moins une empreinte a changé, 2 vérification impossible.
set -euo pipefail

dockerfile="$(cd "$(dirname "$0")" && pwd)/Dockerfile"
outdated=0
checked=0

while read -r image pinned; do
  checked=$((checked + 1))
  if ! current="$(docker buildx imagetools inspect --format '{{.Manifest.Digest}}' "$image" 2>/dev/null)" || [ -z "$current" ]; then
    echo "Impossible de lire l'empreinte de $image (Docker ou réseau)." >&2
    exit 2
  fi
  if [ "$current" = "$pinned" ]; then
    echo "À jour       : $image"
  else
    echo "Nouvelle empreinte : $image"
    echo "  actuelle dans le Dockerfile : $pinned"
    echo "  publiée                     : $current"
    outdated=1
  fi
done < <(sed -n 's/^FROM \([^@ ]*\)@\(sha256:[0-9a-f]*\) AS jdk.*/\1 \2/p' "$dockerfile")

if [ "$checked" -eq 0 ]; then
  echo "Aucune image trouvée dans $dockerfile." >&2
  exit 2
fi
if [ "$outdated" -eq 1 ]; then
  echo "Pour mettre à jour : remplacer l'empreinte dans infra/sandbox/Dockerfile, reconstruire les images (voir README), puis lancer mvnw verify."
fi
exit "$outdated"
