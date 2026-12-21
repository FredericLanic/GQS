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
 * Le résultat d'un contrôle de qualité.
 *
 * @param scope     ce qui est jugé : {@link #GLOBAL} ou une techno ({@code java}, {@code typescript})
 * @param name      le nom du contrôle, par exemple {@code coverage}
 * @param status    réussi, échoué ou non évalué
 * @param actual    la valeur mesurée, en texte ({@code absente} si elle manque)
 * @param threshold le seuil demandé, en texte
 */
public record CheckResult(String scope, String name, CheckStatus status, String actual, String threshold) {

  /** Le scope du dépôt entier. */
  public static final String GLOBAL = "global";

  public CheckResult {
    Objects.requireNonNull(status, "status");
    requireText(scope, "scope");
    requireText(name, "name");
    requireText(actual, "actual");
    requireText(threshold, "threshold");
  }

  private static void requireText(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("Champ vide : " + field);
    }
  }
}
