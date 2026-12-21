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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class QualityChecksTest {

  private static QualityReport report(GateStatus gate, List<GateCondition> conditions, Optional<Double> coverage) {
    QualityMeasures measures = new QualityMeasures(coverage, 0, 100, 0, 0, 0, Rating.A, Rating.A, Rating.A);
    return new QualityReport(gate, conditions, measures, "http://sonar/dashboard");
  }

  @Test
  void aPassedGateAndEnoughCoverageArePublishable() {
    List<CheckResult> checks = QualityChecks.of(report(GateStatus.PASSED, List.of(), Optional.of(97.1)));

    assertThat(checks).extracting(CheckResult::name).containsExactly(QualityChecks.GATE, CoverageCheck.NAME);
    assertThat(new Judgement(checks).verdict()).isEqualTo(Verdict.PUBLISHABLE);
    assertThat(checks.get(0).detail()).isEmpty();
  }

  @Test
  void aRefusedGateRejectsAndExplainsWhy() {
    GateCondition unmet = new GateCondition("new_coverage", false, "70", "80");
    GateCondition empty = new GateCondition("bugs", false, "", "0");
    GateCondition met = new GateCondition("duplication", true, "0", "3");

    List<CheckResult> checks = QualityChecks.of(report(GateStatus.FAILED, List.of(unmet, met, empty), Optional.of(97.1)));

    assertThat(checks.get(0).status()).isEqualTo(CheckStatus.FAILED);
    assertThat(checks.get(0).detail()).isEqualTo("new_coverage = 70 (seuil 80) ; bugs = aucune mesure (seuil 0)");
    assertThat(new Judgement(checks).verdict()).isEqualTo(Verdict.REJECTED);
  }

  @Test
  void aRefusedGateWithoutAnyUnmetConditionStillSaysSomething() {
    List<CheckResult> checks = QualityChecks.of(report(GateStatus.FAILED, List.of(), Optional.of(97.1)));

    assertThat(checks.get(0).detail()).isEqualTo("barrière refusée, conditions non lues");
  }

  @Test
  void anAbsentCoverageMakesTheVerdictUncertainEvenWithAPassedGate() {
    List<CheckResult> checks = QualityChecks.of(report(GateStatus.PASSED, List.of(), Optional.empty()));

    assertThat(new Judgement(checks).verdict()).isEqualTo(Verdict.UNCERTAIN);
  }

  @Test
  void coverageBelowTheMinimumRejects() {
    List<CheckResult> checks = QualityChecks.of(report(GateStatus.PASSED, List.of(), Optional.of(79.0)));

    assertThat(new Judgement(checks).verdict()).isEqualTo(Verdict.REJECTED);
  }

  private static List<CheckResult> checksWith(Map<String, Integer> lines, Map<String, CoverageCounts> coverage) {
    QualityMeasures measures = new QualityMeasures(Optional.of(97.1), 0, 100, 0, 0, 0, Rating.A, Rating.A, Rating.A,
        lines, coverage);
    return QualityChecks.of(new QualityReport(GateStatus.PASSED, List.of(), measures, "http://sonar/dashboard"));
  }

  @Test
  void judgesEachTechnologySonarCounted() {
    List<CheckResult> checks = checksWith(Map.of("java", 900, "ts", 100),
        Map.of("java", new CoverageCounts(1000, 30), "ts", new CoverageCounts(100, 10)));

    assertThat(checks).extracting(CheckResult::scope).containsExactly("global", "global", "java", "typescript");
    assertThat(checks.get(2).actual()).hasValue(97.0);
    assertThat(checks.get(3).actual()).hasValue(90.0);
    assertThat(new Judgement(checks).verdict()).isEqualTo(Verdict.PUBLISHABLE);
  }

  @Test
  void aWellTestedGlobalDoesNotHideAPoorlyTestedTechnology() {
    List<CheckResult> checks = checksWith(Map.of("java", 900, "ts", 100),
        Map.of("java", new CoverageCounts(1000, 30), "ts", new CoverageCounts(100, 60)));

    assertThat(checks.get(1).status()).isEqualTo(CheckStatus.PASSED);
    assertThat(checks.get(3).status()).isEqualTo(CheckStatus.FAILED);
    assertThat(new Judgement(checks).verdict()).isEqualTo(Verdict.REJECTED);
  }

  @Test
  void aTechnologyWithoutCoverageReportIsNotEvaluated() {
    List<CheckResult> checks = checksWith(Map.of("java", 900, "ts", 100),
        Map.of("java", new CoverageCounts(1000, 30)));

    assertThat(checks.get(3).status()).isEqualTo(CheckStatus.NOT_EVALUATED);
    assertThat(new Judgement(checks).verdict()).isEqualTo(Verdict.UNCERTAIN);
  }

  @Test
  void aTechnologyWithNothingToCoverIsNotEvaluated() {
    List<CheckResult> checks = checksWith(Map.of("java", 900), Map.of("java", new CoverageCounts(0, 0)));

    assertThat(checks.get(2).status()).isEqualTo(CheckStatus.NOT_EVALUATED);
  }

  @Test
  void languagesWeDoNotJudgeAddNoCheck() {
    List<CheckResult> checks = checksWith(Map.of("java", 900, "css", 11), Map.of("java", new CoverageCounts(10, 0)));

    assertThat(checks).extracting(CheckResult::scope).containsExactly("global", "global", "java");
  }
}
