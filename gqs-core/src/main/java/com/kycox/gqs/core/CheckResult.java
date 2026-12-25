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
import java.util.OptionalDouble;

/**
 * Le résultat d'un contrôle de qualité. Les nombres restent des nombres : c'est l'affichage qui les met en forme.
 *
 * @param scope     ce qui est jugé : {@link #GLOBAL} ou une techno ({@code java}, {@code typescript})
 * @param name      le nom du contrôle, par exemple {@code coverage}
 * @param status    réussi, réussi avec avertissement, échoué ou non évalué
 * @param actual    la valeur mesurée, vide si le contrôle n'est pas numérique ou si la mesure manque
 * @param threshold le seuil demandé, vide si le contrôle n'est pas numérique
 * @param detail    une explication courte, vide si le contrôle est réussi ; la liste des points à revoir s'il y a
 *                  des avertissements
 */
public record CheckResult(String scope, String name, CheckStatus status, OptionalDouble actual,
    OptionalDouble threshold, String detail) {

  /** Le scope du dépôt entier. */
  public static final String GLOBAL = "global";

  public CheckResult {
    Objects.requireNonNull(status, "status");
    Objects.requireNonNull(actual, "actual");
    Objects.requireNonNull(threshold, "threshold");
    Objects.requireNonNull(detail, "detail");
    requireText(scope, "scope");
    requireText(name, "name");
  }

  private static void requireText(String value, String field) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("Champ vide : " + field);
    }
  }
}
