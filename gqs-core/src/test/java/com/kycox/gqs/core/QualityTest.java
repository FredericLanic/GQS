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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class QualityTest {

  private static QualityMeasures measures(Optional<Double> coverage, double duplication, int bugs) {
    return new QualityMeasures(coverage, duplication, 100, bugs, 0, 0, Rating.A, Rating.A, Rating.A);
  }

  @Test
  void ratingsGoFromAToE() {
    assertThat(Rating.fromScore(1)).isEqualTo(Rating.A);
    assertThat(Rating.fromScore(5)).isEqualTo(Rating.E);
    assertThatThrownBy(() -> Rating.fromScore(0)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> Rating.fromScore(6)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void anAbsentCoverageIsNotZero() {
    assertThat(measures(Optional.empty(), 0, 0).coverage()).isEmpty();
    assertThat(measures(Optional.of(0.0), 0, 0).coverage()).contains(0.0);
  }

  @Test
  void theCoverageValueIsEmptyWhenAbsent() {
    assertThat(measures(Optional.empty(), 0, 0).coverageValue()).isEmpty();
    assertThat(measures(Optional.of(97.1), 0, 0).coverageValue()).hasValue(97.1);
  }

  @Test
  void refusesImpossibleMeasures() {
    assertThatThrownBy(() -> measures(Optional.of(100.1), 0, 0)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> measures(Optional.of(-1.0), 0, 0)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> measures(Optional.empty(), 101, 0)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> measures(Optional.empty(), 0, -1)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void refusesEachNegativeCount() {
    assertThatThrownBy(() -> new QualityMeasures(Optional.empty(), 0, -1, 0, 0, 0, Rating.A, Rating.A, Rating.A))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new QualityMeasures(Optional.empty(), 0, 0, 0, -1, 0, Rating.A, Rating.A, Rating.A))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new QualityMeasures(Optional.empty(), 0, 0, 0, 0, -1, Rating.A, Rating.A, Rating.A))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new QualityMeasures(Optional.empty(), -0.5, 0, 0, 0, 0, Rating.A, Rating.A, Rating.A))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void anAnalysisFailureKeepsItsMessageAndCause() {
    IllegalStateException cause = new IllegalStateException();

    assertThat(new AnalysisException("Sonar injoignable.")).hasMessage("Sonar injoignable.").hasNoCause();
    assertThat(new AnalysisException("Échec.", cause)).hasMessage("Échec.").hasCause(cause);
    assertThat(new RepositoryAnalysisException("Scanner en échec.")).hasMessage("Scanner en échec.").hasNoCause();
  }

  @Test
  void anAnalysisRequestKeepsWhatItWasGiven() {
    BuildOutputs outputs = new BuildOutputs() {
    };
    CommitSha commit = new CommitSha("0123456789abcdef0123456789abcdef01234567");
    AnalysisRequest request =
        new AnalysisRequest(new RepositoryUrl("auteur", "depot"), commit, Path.of("clone"), outputs);

    assertThat(request.repository()).hasToString("auteur/depot");
    assertThat(request.commit()).isEqualTo(commit);
    assertThat(request.sources()).isEqualTo(Path.of("clone"));
    assertThat(request.outputs()).isSameAs(outputs);
  }

  @Test
  void anAnalysisRequestRefusesAWebModuleThatIsNotSafe() {
    BuildOutputs outputs = new BuildOutputs() {
    };
    CommitSha commit = new CommitSha("0123456789abcdef0123456789abcdef01234567");
    RepositoryUrl repository = new RepositoryUrl("auteur", "depot");

    assertThat(new AnalysisRequest(repository, commit, Path.of("clone"), outputs, List.of("modules/web", ".")).webModules())
        .containsExactly("modules/web", ".");
    assertThatThrownBy(() -> new AnalysisRequest(repository, commit, Path.of("clone"), outputs, List.of("../web")))
        .isInstanceOf(InvalidProjectConfigurationException.class).hasMessageContaining("../web");
  }

  @Test
  void aReportKeepsItsConditionsAsTheyWere() {
    List<GateCondition> conditions = new ArrayList<>(List.of(new GateCondition("coverage", true, "97.3", "70")));
    QualityReport report = new QualityReport(GateStatus.PASSED, conditions, measures(Optional.of(97.3), 0, 0), "url");
    conditions.clear();

    assertThat(report.conditions()).hasSize(1);
  }

  @Test
  void aBuiltProjectGivesTheOutputsOfItsSession() {
    BuildOutputs outputs = new BuildOutputs() {
    };
    int[] closed = {0};
    SandboxSession session = new SandboxSession() {
      @Override
      public StepResult run(BuildStep step) {
        throw new UnsupportedOperationException();
      }

      @Override
      public BuildOutputs outputs() {
        return outputs;
      }

      @Override
      public void close() {
        closed[0]++;
      }
    };

    try (BuiltProject built = new BuiltProject(new BuildResult(BuildStatus.SUCCEEDED, ""), session)) {
      assertThat(built.outputs()).isSameAs(outputs);
    }
    assertThat(closed[0]).isEqualTo(1);
  }
}
