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

import java.util.OptionalDouble;

/**
 * Ce que Sonar compte pour calculer une couverture : des lignes et des conditions (branches) à couvrir, et celles qui
 * ne le sont pas. On additionne les comptes de plusieurs fichiers, puis on divise : on ne fait jamais la moyenne de
 * pourcentages.
 *
 * @param toCover   lignes et conditions à couvrir
 * @param uncovered lignes et conditions non couvertes, de 0 à {@code toCover}
 */
public record CoverageCounts(long toCover, long uncovered) {

  public CoverageCounts {
    if (toCover < 0 || uncovered < 0 || uncovered > toCover) {
      throw new IllegalArgumentException(
          "Comptes de couverture impossibles : " + uncovered + " non couvertes sur " + toCover);
    }
  }

  /** La somme de deux comptes. */
  public CoverageCounts plus(CoverageCounts other) {
    return new CoverageCounts(Math.addExact(toCover, other.toCover), Math.addExact(uncovered, other.uncovered));
  }

  /** La couverture en pourcentage, comme Sonar ; vide si rien n'est à couvrir (ce n'est ni 0 % ni 100 %). */
  public OptionalDouble percent() {
    return toCover == 0 ? OptionalDouble.empty() : OptionalDouble.of(100.0 * (toCover - uncovered) / toCover);
  }
}
