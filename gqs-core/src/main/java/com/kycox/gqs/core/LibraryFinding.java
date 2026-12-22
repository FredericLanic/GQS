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
 * Une vulnérabilité de gravité haute ou critique dans une bibliothèque du dépôt.
 *
 * @param id identifiant public de la faille (par exemple {@code CVE-2021-44228})
 * @param library la bibliothèque touchée (par exemple {@code org.apache.logging.log4j:log4j-core})
 * @param critical vrai si la gravité est critique, faux si elle est haute
 */
public record LibraryFinding(String id, String library, boolean critical) {

  public LibraryFinding {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(library, "library");
  }
}
