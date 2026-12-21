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

/** Une note de Sonar : A est la meilleure. */
public enum Rating {
  A, B, C, D, E;

  /** @param score 1 pour A, jusqu'à 5 pour E */
  public static Rating fromScore(int score) {
    if (score < 1 || score > values().length) {
      throw new IllegalArgumentException("Note hors de 1 à 5 : " + score);
    }
    return values()[score - 1];
  }
}
