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

import java.util.List;
import java.util.OptionalDouble;
import java.util.stream.Collectors;

/** Les contrôles que GQS tire d'un rapport de qualité. */
public final class QualityChecks {

  /** Le minimum de couverture exigé (CLAUDE.md : 80 %). */
  public static final double MINIMUM_COVERAGE = 80.0;
  /** Le nom du contrôle de la barrière Sonar. */
  public static final String GATE = "gate";

  private QualityChecks() {
  }

  /** La barrière Sonar, puis la couverture du dépôt entier. */
  public static List<CheckResult> of(QualityReport report) {
    return List.of(gate(report), CoverageCheck.evaluate(CheckResult.GLOBAL,
        report.measures().coverageValue(), MINIMUM_COVERAGE));
  }

  private static CheckResult gate(QualityReport report) {
    boolean passed = report.gate() == GateStatus.PASSED;
    String detail = passed ? "" : report.conditions().stream().filter(condition -> !condition.met())
        .map(condition -> condition.metric() + " = " + (condition.actual().isEmpty() ? "aucune mesure"
            : condition.actual()) + " (seuil " + condition.threshold() + ")")
        .collect(Collectors.joining(" ; "));
    if (!passed && detail.isEmpty()) {
      detail = "barrière refusée, conditions non lues";
    }
    return new CheckResult(CheckResult.GLOBAL, GATE, passed ? CheckStatus.PASSED : CheckStatus.FAILED,
        OptionalDouble.empty(), OptionalDouble.empty(), detail);
  }
}
