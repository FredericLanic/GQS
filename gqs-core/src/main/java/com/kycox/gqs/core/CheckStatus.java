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

/** Le résultat d'un contrôle. */
public enum CheckStatus {
  PASSED,
  /** Le contrôle est réussi, mais il y a quelque chose à revoir : cela ne refuse pas le verdict. */
  WARNING,
  FAILED,
  /** Le contrôle n'a pas pu être fait : mesure absente, outil en panne. */
  NOT_EVALUATED
}
