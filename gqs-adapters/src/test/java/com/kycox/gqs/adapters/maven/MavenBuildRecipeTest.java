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
package com.kycox.gqs.adapters.maven;

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.core.BuildOutputs;
import com.kycox.gqs.core.BuildResult;
import com.kycox.gqs.core.BuildStatus;
import com.kycox.gqs.core.BuildStep;
import com.kycox.gqs.core.DetectionSource;
import com.kycox.gqs.core.JavaRuntime;
import com.kycox.gqs.core.NetworkAccess;
import com.kycox.gqs.core.ProjectDescription;
import com.kycox.gqs.core.SandboxSession;
import com.kycox.gqs.core.StepResult;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.junit.jupiter.api.Test;

class MavenBuildRecipeTest {

  private static final StepResult OK = new StepResult(0, false, "BUILD SUCCESS");
  private static final StepResult FAILED = new StepResult(1, false, "There are test failures.");
  private static final StepResult TOO_LONG = new StepResult(137, true, "");
  private static final StepResult MISSING = new StepResult(1, false,
      "Cannot access central in offline mode and the artifact "
          + "org.apache.maven.surefire:surefire-junit-platform:jar:3.5.6 has not been downloaded from it before.");

  private final List<BuildStep> steps = new ArrayList<>();
  private final Deque<StepResult> answers = new ArrayDeque<>();
  private ProjectDescription project =
      new ProjectDescription(JavaRuntime.DEFAULT, DetectionSource.DEFAULT, List.of());

  @Test
  void downloadsThroughTheProxyThenTestsWithoutNetwork() {
    BuildResult result = build(OK, OK);

    assertThat(result).isEqualTo(new BuildResult(BuildStatus.SUCCEEDED, "BUILD SUCCESS"));
    assertThat(steps).extracting(BuildStep::network)
        .containsExactly(NetworkAccess.DEPENDENCIES_ONLY, NetworkAccess.NONE);
    assertThat(steps.getFirst().command()).contains("-DskipTests", "-Djacoco.skip=true");
    // L'étape qui lance les tests garde son contrôle de couverture.
    assertThat(steps.getLast().command()).contains("-o", "verify").doesNotContain("-DskipTests")
        .doesNotContain("-Djacoco.skip=true");
  }

  @Test
  void signsNothingInAnyBuildStep() {
    build(OK, OK);

    assertThat(steps).allSatisfy(step -> assertThat(step.command()).contains("-Dgpg.skip=true"));
  }

  @Test
  void stopsWhenTheDependenciesCannotBeDownloaded() {
    assertThat(build(FAILED).status()).isEqualTo(BuildStatus.DEPENDENCIES_FAILED);
    assertThat(steps).hasSize(1);
  }

  @Test
  void reportsAFailedBuild() {
    assertThat(build(OK, FAILED).status()).isEqualTo(BuildStatus.BUILD_FAILED);
  }

  @Test
  void reportsAStepThatLastsTooLong() {
    assertThat(build(OK, TOO_LONG).status()).isEqualTo(BuildStatus.TIMED_OUT);
  }

  @Test
  void fetchesAnArtifactThatOnlyTheTestsNeedThenTriesAgain() {
    BuildResult result = build(OK, MISSING, OK, OK);

    assertThat(result.status()).isEqualTo(BuildStatus.SUCCEEDED);
    BuildStep fetch = steps.get(2);
    assertThat(fetch.network()).isEqualTo(NetworkAccess.DEPENDENCIES_ONLY);
    assertThat(fetch.command().getLast())
        .contains("<groupId>org.apache.maven.surefire</groupId>", "<version>3.5.6</version>");
  }

  @Test
  void stopsWhenTheMissingArtifactCannotBeFetched() {
    assertThat(build(OK, MISSING, FAILED).status()).isEqualTo(BuildStatus.DEPENDENCIES_FAILED);
  }

  @Test
  void givesUpAfterThreeFetches() {
    BuildResult result = build(OK, MISSING, OK, MISSING, OK, MISSING, OK, MISSING);

    assertThat(result.status()).isEqualTo(BuildStatus.BUILD_FAILED);
    assertThat(steps).hasSize(8);
  }

  @Test
  void activatesTheProfilesOfTheProjectInEveryBuildStep() {
    project = new ProjectDescription(JavaRuntime.JAVA_21, DetectionSource.GQS_YML, List.of("ci", "fast"));

    build(OK, OK);

    assertThat(steps).allSatisfy(step -> assertThat(step.command()).contains("-Pci,fast"));
  }

  @Test
  void activatesNoProfileWhenTheProjectAsksForNone() {
    build(OK, OK);

    assertThat(steps).allSatisfy(step -> assertThat(step.command()).noneMatch(argument -> argument.startsWith("-P")));
  }

  private BuildResult build(StepResult... results) {
    answers.addAll(List.of(results));
    return new MavenBuildRecipe().build(new SandboxSession() {
      @Override
      public StepResult run(BuildStep step) {
        steps.add(step);
        return answers.remove();
      }

      @Override
      public BuildOutputs outputs() {
        return new BuildOutputs() {
        };
      }

      @Override
      public void close() {
        // La recette ne ferme pas le bac à sable : BuildProject s'en charge.
      }
    }, project);
  }
}
