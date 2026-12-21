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
 * Compare une couverture mesurée à un minimum. Une couverture absente ou absurde n'est pas zéro : elle n'est pas
 * évaluée, car le rapport vient du build d'un inconnu et peut être fabriqué.
 */
public final class CoverageCheck {

  /** Le nom du contrôle dans le verdict. */
  public static final String NAME = "coverage";

  private CoverageCheck() {
  }

  /**
   * La couverture est arrondie à une décimale, comme Sonar, avant d'être comparée : ce qui est affiché
   * ne contredit jamais le statut.
   *
   * @param scope    {@link CheckResult#GLOBAL} ou une techno
   * @param coverage la couverture mesurée en pourcent, vide si elle manque
   * @param minimum  le minimum exigé, de 0 à 100
   */
  public static CheckResult evaluate(String scope, OptionalDouble coverage, double minimum) {
    if (!isPercent(minimum)) {
      throw new IllegalArgumentException("Minimum hors de 0 à 100 : " + minimum);
    }
    OptionalDouble threshold = OptionalDouble.of(minimum);
    if (coverage.isEmpty()) {
      return new CheckResult(scope, NAME, CheckStatus.NOT_EVALUATED, OptionalDouble.empty(), threshold,
          "aucun rapport de couverture lu");
    }
    if (!isPercent(coverage.getAsDouble())) {
      return new CheckResult(scope, NAME, CheckStatus.NOT_EVALUATED, OptionalDouble.empty(), threshold,
          "valeur impossible : " + coverage.getAsDouble());
    }
    double rounded = Math.round(coverage.getAsDouble() * 10) / 10.0;
    CheckStatus status = rounded >= minimum ? CheckStatus.PASSED : CheckStatus.FAILED;
    return new CheckResult(scope, NAME, status, OptionalDouble.of(rounded), threshold, "");
  }

  private static boolean isPercent(double value) {
    return value >= 0 && value <= 100;
  }
}
