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

# Run by the post-merge hook, so after every "git pull": on develop, deletes the local branches whose GitHub
# branch is gone (deleted when the PR was merged), if they are merged into develop.
# "git branch -d" refuses an unmerged branch: nothing is ever forced.
# Never blocks a "git pull": any failure is ignored.
set -uo pipefail

[ "$(git branch --show-current)" = "develop" ] || exit 0
git fetch --prune --quiet 2>/dev/null || exit 0

git for-each-ref --format='%(refname:short) %(upstream:track)' refs/heads |
  while read -r branch track; do
    [ "$track" = "[gone]" ] || continue
    if git branch -d "$branch" >/dev/null 2>&1; then
      echo "Local branch deleted (merged): $branch"
    else
      echo "Local branch kept (not merged into develop): $branch"
    fi
  done
exit 0
