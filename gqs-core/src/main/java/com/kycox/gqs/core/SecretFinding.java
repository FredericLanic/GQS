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

import java.util.Objects;

/**
 * Un secret trouvé dans le dépôt : où il est, jamais ce qu'il vaut.
 *
 * @param rule règle qui l'a reconnu (par exemple {@code aws-access-token})
 * @param file fichier, relatif à la racine du dépôt
 * @param line ligne, à partir de 1
 */
public record SecretFinding(String rule, String file, int line) {

  public SecretFinding {
    Objects.requireNonNull(rule, "rule");
    Objects.requireNonNull(file, "file");
    if (line < 1) {
      throw new IllegalArgumentException("Ligne impossible : " + line);
    }
  }
}
