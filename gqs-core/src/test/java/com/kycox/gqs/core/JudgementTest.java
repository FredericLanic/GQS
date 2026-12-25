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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;

class JudgementTest {

  private static CheckResult check(String scope, CheckStatus status) {
    return new CheckResult(scope, "coverage", status, OptionalDouble.of(80.0), OptionalDouble.of(80.0), "");
  }

  @Test
  void everyCheckPassedMeansPublishable() {
    Judgement judgement = new Judgement(List.of(check("java", CheckStatus.PASSED), check("typescript", CheckStatus.PASSED)));

    assertThat(judgement.verdict()).isEqualTo(Verdict.PUBLISHABLE);
    assertThat(judgement.exitCode()).isZero();
    assertThat(judgement.reasons()).isEmpty();
  }

  @Test
  void aWarningIsPublishableWithWarnings() {
    CheckResult warning = check("java", CheckStatus.WARNING);
    Judgement judgement = new Judgement(List.of(check("typescript", CheckStatus.PASSED), warning));

    assertThat(judgement.verdict()).isEqualTo(Verdict.PUBLISHABLE_WITH_WARNINGS);
    assertThat(judgement.exitCode()).isZero();
    assertThat(judgement.warnings()).containsExactly(warning);
    assertThat(judgement.reasons()).isEmpty();
  }

  @Test
  void aWarningNeverHidesAFailureOrAMissingMeasure() {
    CheckResult warning = check("java", CheckStatus.WARNING);

    assertThat(new Judgement(List.of(warning, check("typescript", CheckStatus.FAILED))).verdict())
        .isEqualTo(Verdict.REJECTED);
    assertThat(new Judgement(List.of(warning, check("typescript", CheckStatus.NOT_EVALUATED))).verdict())
        .isEqualTo(Verdict.UNCERTAIN);
  }

  @Test
  void oneFailedTechnologyRejectsTheWholeRepository() {
    CheckResult weak = check("typescript", CheckStatus.FAILED);
    Judgement judgement = new Judgement(List.of(check(CheckResult.GLOBAL, CheckStatus.PASSED), weak));

    assertThat(judgement.verdict()).isEqualTo(Verdict.REJECTED);
    assertThat(judgement.exitCode()).isEqualTo(1);
    assertThat(judgement.reasons()).containsExactly(weak);
  }

  @Test
  void aMissingMeasureMakesTheVerdictUncertain() {
    CheckResult missing = check("java", CheckStatus.NOT_EVALUATED);
    Judgement judgement = new Judgement(List.of(check("typescript", CheckStatus.PASSED), missing));

    assertThat(judgement.verdict()).isEqualTo(Verdict.UNCERTAIN);
    assertThat(judgement.exitCode()).isEqualTo(1);
    assertThat(judgement.reasons()).containsExactly(missing);
  }

  @Test
  void aFailureWinsOverAMissingMeasure() {
    CheckResult failed = check("java", CheckStatus.FAILED);
    CheckResult missing = check("typescript", CheckStatus.NOT_EVALUATED);

    Judgement judgement = new Judgement(List.of(missing, failed));

    assertThat(judgement.verdict()).isEqualTo(Verdict.REJECTED);
    assertThat(judgement.reasons()).containsExactly(failed, missing);
  }

  @Test
  void withoutAnyCheckNothingCanBeSaid() {
    Judgement judgement = new Judgement(List.of());

    assertThat(judgement.verdict()).isEqualTo(Verdict.UNCERTAIN);
    assertThat(judgement.exitCode()).isEqualTo(1);
  }

  @Test
  void theChecksCannotBeChangedAfterwards() {
    List<CheckResult> source = new ArrayList<>(List.of(check("java", CheckStatus.PASSED)));
    Judgement judgement = new Judgement(source);

    source.add(check("java", CheckStatus.FAILED));

    assertThat(judgement.verdict()).isEqualTo(Verdict.PUBLISHABLE);
    assertThatThrownBy(() -> judgement.checks().add(check("java", CheckStatus.FAILED)))
        .isInstanceOf(UnsupportedOperationException.class);
  }

  @Test
  void aCheckResultNeedsItsFields() {
    OptionalDouble none = OptionalDouble.empty();
    assertThatThrownBy(() -> new CheckResult(" ", "coverage", CheckStatus.PASSED, none, none, ""))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new CheckResult("java", null, CheckStatus.PASSED, none, none, ""))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new CheckResult("java", "coverage", null, none, none, ""))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new CheckResult("java", "coverage", CheckStatus.PASSED, null, none, ""))
        .isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new CheckResult("java", "coverage", CheckStatus.PASSED, none, none, null))
        .isInstanceOf(NullPointerException.class);
  }

  @Test
  void coverageAtTheMinimumPasses() {
    CheckResult result = CoverageCheck.evaluate("java", OptionalDouble.of(80.0), 80.0);

    assertThat(result.status()).isEqualTo(CheckStatus.PASSED);
    assertThat(result.scope()).isEqualTo("java");
    assertThat(result.name()).isEqualTo(CoverageCheck.NAME);
    assertThat(result.actual()).hasValue(80.0);
    assertThat(result.threshold()).hasValue(80.0);
    assertThat(result.detail()).isEmpty();
  }

  @Test
  void coverageBelowTheMinimumFails() {
    assertThat(CoverageCheck.evaluate("typescript", OptionalDouble.of(79.9), 80.0).status()).isEqualTo(CheckStatus.FAILED);
  }

  @Test
  void anAbsentCoverageIsNotEvaluatedAndNeverZero() {
    CheckResult result = CoverageCheck.evaluate(CheckResult.GLOBAL, OptionalDouble.empty(), 80.0);

    assertThat(result.status()).isEqualTo(CheckStatus.NOT_EVALUATED);
    assertThat(result.actual()).isEmpty();
    assertThat(result.detail()).isEqualTo("aucun rapport de couverture lu");
  }

  @Test
  void whatIsDisplayedNeverContradictsTheStatus() {
    CheckResult result = CoverageCheck.evaluate("java", OptionalDouble.of(79.96), 80.0);

    assertThat(result.actual()).hasValue(80.0);
    assertThat(result.status()).isEqualTo(CheckStatus.PASSED);
    assertThat(CoverageCheck.evaluate("java", OptionalDouble.of(79.94), 80.0).status()).isEqualTo(CheckStatus.FAILED);
  }

  @Test
  void anAbsurdCoverageIsNotEvaluated() {
    for (double absurd : new double[] {Double.NaN, Double.POSITIVE_INFINITY, 150.0, -1.0}) {
      CheckResult result = CoverageCheck.evaluate("java", OptionalDouble.of(absurd), 80.0);

      assertThat(result.status()).isEqualTo(CheckStatus.NOT_EVALUATED);
      assertThat(result.actual()).isEmpty();
      assertThat(result.detail()).startsWith("valeur impossible");
    }
  }

  @Test
  void refusesAnImpossibleMinimum() {
    assertThatThrownBy(() -> CoverageCheck.evaluate("java", OptionalDouble.of(90.0), 101.0))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> CoverageCheck.evaluate("java", OptionalDouble.of(90.0), Double.NaN))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aJudgementNeedsItsChecks() {
    assertThatThrownBy(() -> new Judgement(null)).isInstanceOf(NullPointerException.class);
  }
}
