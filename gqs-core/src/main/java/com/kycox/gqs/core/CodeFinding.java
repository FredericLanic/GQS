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
 * Un problème de sécurité trouvé dans le code Java compilé.
 *
 * @param type le type de problème, par exemple {@code SQL_INJECTION_JDBC}
 * @param location la classe et la ligne, par exemple {@code com.exemple.Dao:42} (jamais un extrait du code)
 * @param high vrai si l'outil l'estime de priorité haute, faux si moyenne
 */
public record CodeFinding(String type, String location, boolean high) {

  public CodeFinding {
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(location, "location");
  }
}
