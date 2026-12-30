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
package com.kycox.gqs.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.core.AnalysisStep;
import com.kycox.gqs.core.StepProgress;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class StepViewTest {

  private static final Instant START = Instant.parse("2026-12-29T10:00:00Z");

  @ParameterizedTest
  @CsvSource({"0,0 s", "59,59 s", "60,1 min 00 s", "125,2 min 05 s", "3900,65 min 00 s", "-5,0 s"})
  void saysHowLongAStepLasted(int seconds, String duration) {
    StepProgress step = new StepProgress(AnalysisStep.BUILD, START, Optional.of(START.plusSeconds(seconds)));

    assertThat(StepView.describeRunning(List.of(step), START.plusSeconds(9999)))
        .containsExactly(new StepView("Bac à sable : build et tests", "a duré " + duration));
  }

  @Test
  void saysSinceWhenAStepLasts() {
    StepProgress step = new StepProgress(AnalysisStep.SONAR, START, Optional.empty());

    assertThat(StepView.describeRunning(List.of(step), START.plusSeconds(42)))
        .containsExactly(new StepView("Analyse Sonar", "en cours depuis 42 s"));
  }

  @Test
  void givesNoDurationToAStepLeftOpenByAFinishedAnalysis() {
    StepProgress step = new StepProgress(AnalysisStep.SONAR, START, Optional.empty());

    assertThat(StepView.describeAfterTheResult(List.of(step)))
        .containsExactly(new StepView("Analyse Sonar", "durée inconnue"));
  }

  @Test
  void keepsHowLongAStepLastedAfterTheResult() {
    StepProgress step = new StepProgress(AnalysisStep.BUILD, START, Optional.of(START.plusSeconds(42)));

    assertThat(StepView.describeAfterTheResult(List.of(step)))
        .containsExactly(new StepView("Bac à sable : build et tests", "a duré 42 s"));
  }

  @Test
  void givesEachStepItsOwnName() {
    assertThat(Arrays.stream(AnalysisStep.values())
        .map(step -> names(step).getFirst()))
        .doesNotHaveDuplicates().hasSize(AnalysisStep.values().length);
  }

  @Test
  void tellsAFirstBuildFromTheOnesAfterAMissingDependency() {
    assertThat(names(AnalysisStep.CLONE, AnalysisStep.DEPENDENCIES, AnalysisStep.BUILD, AnalysisStep.DEPENDENCIES,
        AnalysisStep.BUILD, AnalysisStep.DEPENDENCIES, AnalysisStep.BUILD, AnalysisStep.SONAR))
        .containsExactly(
            "Clone du dépôt",
            "Bac à sable : dépendances et compilation",
            "Bac à sable : build et tests : dépendance manquante",
            "Bac à sable : téléchargement d'une dépendance manquante",
            "Bac à sable : build et tests (2e essai) : dépendance manquante",
            "Bac à sable : téléchargement d'une dépendance manquante",
            "Bac à sable : build et tests (3e essai)",
            "Analyse Sonar");
  }

  private static List<String> names(AnalysisStep... steps) {
    List<StepProgress> started = Arrays.stream(steps)
        .map(step -> new StepProgress(step, START, Optional.empty()))
        .toList();
    return StepView.describeRunning(started, START).stream().map(StepView::name).toList();
  }
}
