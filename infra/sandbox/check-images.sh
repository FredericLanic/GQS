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

# Reminder: for each base image of the Dockerfile (Java LTS 17, 21, 25), tells whether a new digest exists
# for the same tag. Changes nothing: read-only (no image is downloaded). Dependabot does not track these images (D26).
# Usage: ./infra/sandbox/check-images.sh
# Exit code: 0 everything is up to date, 1 at least one digest has changed, 2 the check could not be done.
set -euo pipefail

dockerfile="$(cd "$(dirname "$0")" && pwd)/Dockerfile"
outdated=0
checked=0

while read -r image pinned; do
  checked=$((checked + 1))
  if ! current="$(docker buildx imagetools inspect --format '{{.Manifest.Digest}}' "$image" 2>/dev/null)" || [ -z "$current" ]; then
    echo "Cannot read the digest of $image (Docker or network)." >&2
    exit 2
  fi
  if [ "$current" = "$pinned" ]; then
    echo "Up to date: $image"
  else
    echo "New digest: $image"
    echo "  in the Dockerfile: $pinned"
    echo "  published:         $current"
    outdated=1
  fi
done < <(sed -n 's/^FROM \([^@ ]*\)@\(sha256:[0-9a-f]*\) AS jdk.*/\1 \2/p' "$dockerfile")

if [ "$checked" -eq 0 ]; then
  echo "No image found in $dockerfile." >&2
  exit 2
fi
if [ "$outdated" -eq 1 ]; then
  echo "To update: replace the digest in infra/sandbox/Dockerfile, rebuild the images (see README), then run mvnw verify."
fi
exit "$outdated"
