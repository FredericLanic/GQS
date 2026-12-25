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

/** Ce que GQS conclut sur un dépôt. */
public enum Verdict {
  /** Tous les contrôles ont été faits et sont réussis. */
  PUBLISHABLE(0),
  /** Aucun échec et toutes les mesures sont là, mais au moins un contrôle demande une relecture. */
  PUBLISHABLE_WITH_WARNINGS(0),
  /** Au moins un contrôle est échoué. */
  REJECTED(1),
  /** Aucun échec, mais au moins une mesure manque : on ne peut pas se fier au résultat. */
  UNCERTAIN(1);

  private final int exitCode;

  Verdict(int exitCode) {
    this.exitCode = exitCode;
  }

  /** Le code de sortie de la commande (D15) : 0 si le dépôt est publiable (avec ou sans avertissements), 1 sinon. */
  public int exitCode() {
    return exitCode;
  }
}
