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

/** Identifiant complet d'un commit : un verdict porte toujours sur un commit précis. */
public record CommitSha(String value) {

  private static final Pattern FULL_SHA = Pattern.compile("[0-9a-f]{40}");

  public CommitSha {
    if (value == null || !FULL_SHA.matcher(value).matches()) {
      throw new IllegalArgumentException("Identifiant de commit invalide : " + value);
    }
  }
}
