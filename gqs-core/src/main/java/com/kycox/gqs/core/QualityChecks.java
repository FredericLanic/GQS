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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.stream.Collectors;

/** Les contrôles que GQS tire d'un rapport de qualité. */
public final class QualityChecks {

  /** Le minimum de couverture exigé (CLAUDE.md : 80 %). */
  public static final double MINIMUM_COVERAGE = 80.0;
  /** Le nom du contrôle de la barrière Sonar. */
  public static final String GATE = "gate";

  /** Les technos jugées : clé de langage de Sonar, puis nom du scope dans le verdict. */
  private static final Map<String, String> TECHNOLOGIES = Map.of("java", "java", "ts", "typescript");

  private QualityChecks() {
  }

  /**
   * La barrière Sonar, la couverture du dépôt entier, puis la couverture de chaque techno que Sonar a comptée
   * (java, typescript). Une techno présente sans rapport de couverture n'est pas évaluée : elle ne passe pas pour
   * bien testée parce que le reste l'est.
   */
  public static List<CheckResult> of(QualityReport report) {
    QualityMeasures measures = report.measures();
    List<CheckResult> checks = new ArrayList<>();
    checks.add(gate(report));
    checks.add(CoverageCheck.evaluate(CheckResult.GLOBAL, measures.coverageValue(), MINIMUM_COVERAGE));
    TECHNOLOGIES.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(technology -> {
      if (measures.linesByLanguage().containsKey(technology.getKey())) {
        OptionalDouble coverage = measures.coverageByLanguage().containsKey(technology.getKey())
            ? measures.coverageByLanguage().get(technology.getKey()).percent() : OptionalDouble.empty();
        checks.add(CoverageCheck.evaluate(technology.getValue(), coverage, MINIMUM_COVERAGE));
      }
    });
    return checks;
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
