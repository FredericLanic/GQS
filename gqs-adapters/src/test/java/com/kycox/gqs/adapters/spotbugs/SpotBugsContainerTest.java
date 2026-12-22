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
package com.kycox.gqs.adapters.spotbugs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.adapters.docker.DockerCli;
import com.kycox.gqs.adapters.sandbox.DockerBuildOutputs;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.BuildOutputs;
import com.kycox.gqs.core.StepResult;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** Les commandes envoyées à Docker pour SpotBugs, sans Docker. */
class SpotBugsContainerTest {

  private static final StepResult OK = new StepResult(0, false, "");
  private static final BuildOutputs OUTPUTS = new DockerBuildOutputs("build-volume");

  private final List<String> commands = new ArrayList<>();
  private final List<String> warnings = new ArrayList<>();
  private Function<String, StepResult> answers = command -> OK;

  private final DockerCli docker = (arguments, environment, timeout) -> {
    String command = String.join(" ", arguments);
    commands.add(command);
    return answers.apply(command);
  };

  private SpotBugsContainer container() {
    return new SpotBugsContainer(docker, SpotBugsSettings.defaults(), ResourceLimits.DEFAULTS, warnings::add);
  }

  private String scanCommand() {
    return commands.stream().filter(command -> command.startsWith("run ")).findFirst().orElseThrow();
  }

  @Test
  void spotBugsHasNoNetworkNoRightAndNoWritableFileSystemAndSeesTheBuildReadOnly() {
    container().scan(OUTPUTS);

    assertThat(scanCommand()).contains("--network none", "--cap-drop ALL", "no-new-privileges", "--read-only",
        "--user 1000:1000", "--memory 4g", "--pids-limit 1024", "--volume build-volume:/build:ro",
        SpotBugsSettings.defaults().image());
    assertThat(scanCommand()).doesNotContain("--network host").doesNotContain("--network bridge");
  }

  @Test
  void spotBugsSeesNeitherTheSourcesNorAnyToken() {
    container().scan(OUTPUTS);

    assertThat(scanCommand()).doesNotContain("SONAR").doesNotContain("--env TOKEN").doesNotContain("/scan")
        .doesNotContain("--volume gqs-");
    assertThat(commands).noneMatch(command -> command.startsWith("cp ") || command.startsWith("volume create"));
  }

  @Test
  void onlyOurOwnFilterAndTheSecurityCategoryAreUsed() {
    container().scan(OUTPUTS);

    assertThat(scanCommand()).contains("category=\"SECURITY\"", "-include /tmp/filter.xml", "-medium",
        "'*/target/classes'", "-analyzeFromFile /tmp/classes.txt", "-auxclasspathFromFile /tmp/aux.txt")
        .doesNotContain("-low").doesNotContain("/build/src/pom.xml");
  }

  @Test
  void theContainerIsDestroyedEvenIfTheSearchFails() {
    answers = command -> command.startsWith("run ") ? new StepResult(1, false, "") : OK;

    container().scan(OUTPUTS);

    assertThat(commands.getLast()).startsWith("rm --force --volumes gqs-").endsWith("-spotbugs");
  }

  @Test
  void theMissingImageIsSaidInPlainWordsWithTheCommandToBuildIt() {
    answers = command -> command.startsWith("image inspect") ? new StepResult(1, false, "No such image") : OK;

    assertThatThrownBy(() -> container().scan(OUTPUTS)).isInstanceOf(AnalysisException.class)
        .hasMessageContaining("gqs-spotbugs:4.10.5-1.14.0 n'existe pas")
        .hasMessageContaining("docker build -t gqs-spotbugs:4.10.5-1.14.0 infra/spotbugs");
    assertThat(commands).noneMatch(command -> command.startsWith("run "));
  }

  @Test
  void aBuildThatIsNotADockerVolumeIsRefused() {
    assertThatThrownBy(() -> container().scan(new BuildOutputs() { }))
        .isInstanceOf(AnalysisException.class).hasMessageContaining("volume d'un bac à sable Docker");
  }

  @Test
  void cancelDestroysTheSearchInProgress() {
    SpotBugsContainer container = container();
    answers = command -> {
      if (command.startsWith("run ")) {
        container.cancel();
      }
      return OK;
    };

    container.scan(OUTPUTS);

    assertThat(commands.stream().filter(command -> command.startsWith("rm --force")).count()).isEqualTo(2);
  }

  @Test
  void cancelDoesNothingWhenNothingIsRunning() {
    container().cancel();

    assertThat(commands).isEmpty();
  }

  @Test
  void aContainerThatCannotBeRemovedIsAWarningButAlreadyRemovedIsNot() {
    answers = command -> command.startsWith("rm ") ? new StepResult(1, false, "Error: No such container: x") : OK;
    container().scan(OUTPUTS);
    assertThat(warnings).isEmpty();

    answers = command -> command.startsWith("rm ") ? new StepResult(1, false, "daemon error") : OK;
    container().scan(OUTPUTS);
    assertThat(warnings).hasSize(1).first().asString().contains("docker rm").contains("daemon error");
  }
}
