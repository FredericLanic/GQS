/*
  Copyright (C) 2026  Frédéric Lanic

  This program is free software: you can redistribute it and/or modify
  it under the terms of the GNU Affero General Public License as published
  by the Free Software Foundation, either version 3 of the License, or
  any later version.

  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
  GNU Affero General Public License for more details.

  You should have received a copy of the GNU Affero General Public License
  along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.kycox.gqs.core;

import java.util.regex.Pattern;

/** Branche, étiquette ou commit demandé. Le nom est vérifié : il ne peut pas passer pour une option de Git. */
public record GitRef(String name) {

  private static final Pattern SAFE_NAME = Pattern.compile("(?!.*\\.\\.)[A-Za-z0-9_](?:[A-Za-z0-9._/-]*[A-Za-z0-9_])?");

  /** La branche par défaut du dépôt. */
  public static final GitRef DEFAULT_BRANCH = new GitRef("HEAD");

  public GitRef {
    if (name == null || !SAFE_NAME.matcher(name).matches()) {
      throw new InvalidGitRefException(name);
    }
  }
}
