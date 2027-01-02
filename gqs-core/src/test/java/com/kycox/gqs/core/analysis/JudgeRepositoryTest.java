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
package com.kycox.gqs.core.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.BuildStatus;
import com.kycox.gqs.core.CheckStatus;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.analysis.JudgeRepository.Outcome;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class JudgeRepositoryTest {

  private final AnalysisFixture fixture = new AnalysisFixture();

  @Test
  void announcesEachFactAsSoonAsItIsKnown() {
    Outcome outcome = run();

    assertThat(outcome).isInstanceOfSatisfying(Outcome.Judged.class,
        judged -> assertThat(judged.report()).isEqualTo("verdict " + judged.judgement().verdict()));
    assertThat(fixture.events).containsExactly("étape CLONE", "projet récupéré", "build réussi", "rapport Sonar",
        "étape SECRETS", "secrets", "étape LIBRARIES", "bibliothèques", "étape CODE_SECURITY", "code", "verdict",
        "fin de la surveillance");
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {
      "DEPENDENCIES_FAILED | préparation impossible (dépendances ou compilation)",
      "BUILD_FAILED        | échec du build ou des tests",
      "TIMED_OUT           | durée maximale dépassée"})
  void givesTheReasonOfAFailedBuild(BuildStatus status, String reason) {
    fixture.build = status;

    Outcome outcome = run();

    assertThat(outcome).isEqualTo(new Outcome.BuildFailed(AnalysisFixture.COMMIT.value(), reason));
    assertThat(fixture.events).contains("build échoué : trace, " + reason).doesNotContain("rapport Sonar");
  }

  @Test
  void saysNothingOfABuildThatFailedBecauseOfAnInterruption() {
    fixture.build = BuildStatus.BUILD_FAILED;
    fixture.stopped = true;

    Outcome outcome = run();

    assertThat(outcome).isEqualTo(new Outcome.Interrupted());
    assertThat(fixture.events).containsExactly("étape CLONE", "projet récupéré", "fin de la surveillance");
  }

  @Test
  void leavesACheckNotEvaluatedWhenItsScannerFails() {
    fixture.secretScannerDown = true;

    run();

    assertThat(fixture.checks.getFirst().status()).isEqualTo(CheckStatus.NOT_EVALUATED);
    assertThat(fixture.checks.getFirst().detail()).isEqualTo("recherche impossible : Docker ne répond pas");
    assertThat(fixture.events).contains("bibliothèques", "code", "verdict");
  }

  @Test
  void letsASonarOutageThrough() {
    fixture.sonarDown = true;

    assertThatThrownBy(this::run).isInstanceOf(AnalysisException.class);
  }

  @Test
  void holdsAFailureCausedByAnInterruptionAsAnInterruption() {
    fixture.sonarDown = true;
    fixture.stopped = true;

    assertThat(run()).isEqualTo(new Outcome.Interrupted());
  }

  private Outcome run() {
    return fixture.analysis().judge(RepositoryUrl.parse("https://github.com/owner/repo"), new GitRef("main"),
        Path.of("clone"), fixture);
  }
}
