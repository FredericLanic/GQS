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
package com.kycox.gqs.web;

/** La page demandée, lue dans l'adresse. */
record PageQuery(int page, int size) {

  /** Sans valeur dans l'adresse : la première page de 20 demandes. */
  static final String DEFAULT_PAGE = "1";
  static final String DEFAULT_SIZE = "20";
  private static final int MAXIMUM_SIZE = 100;

  static PageQuery read(String page, String size) {
    return new PageQuery(number(page, Integer.MAX_VALUE), number(size, MAXIMUM_SIZE));
  }

  static PageQuery first() {
    return read(DEFAULT_PAGE, DEFAULT_SIZE);
  }

  private static int number(String text, int maximum) {
    try {
      int value = Integer.parseInt(text);
      if (value >= 1 && value <= maximum) {
        return value;
      }
    } catch (NumberFormatException notANumber) {
      // Refusé comme une valeur hors bornes.
    }
    throw new ApiException(ErrorCode.INVALID_PAGE);
  }
}
