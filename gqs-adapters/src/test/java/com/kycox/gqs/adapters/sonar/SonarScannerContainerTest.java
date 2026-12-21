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
package com.kycox.gqs.adapters.sonar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.adapters.docker.DockerCli;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.AnalysisRequest;
import com.kycox.gqs.core.BuildOutputs;
import com.kycox.gqs.core.StepResult;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** Les commandes envoyées à Docker pour le scanner, sans Docker. */
class SonarScannerContainerTest {

  private static final String SECRET = "squ_tres_secret";
  private static final StepResult OK = new StepResult(0, false, "");

  private final List<String> commands = new ArrayList<>();
  private final List<Map<String, String>> environments = new ArrayList<>();
  private final List<String> warnings = new ArrayList<>();
  private Function<String, StepResult> answers = command -> OK;
  private SonarScannerContainer scanner;

  private final DockerCli docker = (arguments, environment, timeout) -> {
    String command = String.join(" ", arguments);
    commands.add(command);
    environments.add(environment);
    return answers.apply(command);
  };

  private SonarScannerContainer container() {
    scanner = new SonarScannerContainer(docker, SonarSettings.defaults(), new SonarToken(SECRET),
        ResourceLimits.DEFAULTS, warnings::add);
    return scanner;
  }

  private String scannerCommand() {
    return commands.stream().filter(command -> command.startsWith("run ")).findFirst().orElseThrow();
  }

  @Test
  void theTokenIsInNoArgumentAndOnlyTheScannerReceivesItInItsEnvironment() {
    container().scan(SonarPropertiesTest.request("auteur", "depot"));

    assertThat(commands).noneMatch(command -> command.contains(SECRET));
    assertThat(commands).anyMatch(command -> command.contains("--env SONAR_TOKEN "));
    for (int i = 0; i < commands.size(); i++) {
      Map<String, String> expected = commands.get(i).startsWith("run ") ? Map.of("SONAR_TOKEN", SECRET) : Map.of();
      assertThat(environments.get(i)).as(commands.get(i)).isEqualTo(expected);
    }
  }

  @Test
  void theScannerReachesOnlySonarAndIsLockedDown() {
    container().scan(SonarPropertiesTest.request("auteur", "depot"));

    assertThat(scannerCommand()).contains("--network gqs-sonar_scan", "--user 1000:1000", "--cap-drop ALL",
        "no-new-privileges", "--read-only", "--memory 4g", "--pids-limit 1024", ":/scan:ro",
        "gqs-1234-work:/build:ro", "--workdir /scan/src", "-Dsonar.projectKey=gqs:auteur:depot")
        .endsWith("-Dsonar.qualitygate.wait=false");
    assertThat(scannerCommand()).contains(SonarSettings.defaults().scannerImage());
  }

  @Test
  void copiesTheOriginalSourcesWithoutGitNorTheProjectProperties() {
    container().scan(SonarPropertiesTest.request("auteur", "depot"));

    assertThat(commands.get(0)).startsWith("volume create gqs-");
    assertThat(commands.get(1)).contains("--network none", "--user 0", "rm -rf /scan/src/.git",
        "/scan/src/sonar-project.properties", "/scan/tsconfig.gqs.json", "/scan/lcov.info",
        "gqs-1234-work:/build:ro", "chown -R 1000:1000 /scan");
    assertThat(commands.get(2)).startsWith("cp " + Path.of("clone").toAbsolutePath() + "/. ");
    assertThat(commands.get(3)).startsWith("start --attach gqs-");
  }

  @Test
  void destroysEverythingAfterwards() {
    container().scan(SonarPropertiesTest.request("auteur", "depot"));

    assertThat(commands.subList(commands.size() - 3, commands.size())).satisfiesExactly(
        command -> assertThat(command).startsWith("rm --force --volumes gqs-").endsWith("-scanner"),
        command -> assertThat(command).startsWith("rm --force --volumes gqs-").endsWith("-scancopy"),
        command -> assertThat(command).startsWith("volume rm --force gqs-").endsWith("-scan"));
  }

  @Test
  void destroysEverythingWhenThePreparationFails() {
    answers = command -> command.startsWith("cp ") ? new StepResult(1, false, "plus de place") : OK;
    AnalysisRequest request = SonarPropertiesTest.request("auteur", "depot");
    SonarScannerContainer failing = container();

    assertThatThrownBy(() -> failing.scan(request)).isInstanceOf(AnalysisException.class)
        .hasMessageContaining("docker cp").hasMessageContaining("plus de place");
    assertThat(commands).anyMatch(command -> command.startsWith("volume rm --force gqs-"));
    assertThat(commands).noneMatch(command -> command.startsWith("run "));
  }

  @Test
  void aFailedRemovalIsOnlyAWarning() {
    answers = command -> command.startsWith("volume rm") ? new StepResult(1, false, "occupé") : OK;

    container().scan(SonarPropertiesTest.request("auteur", "depot"));

    assertThat(warnings).singleElement().asString().contains("volume rm").contains("occupé");
  }

  @Test
  void refusesTheOutputsOfAnotherKindOfSandbox() {
    BuildOutputs elsewhere = new BuildOutputs() {
    };
    AnalysisRequest request = new AnalysisRequest(SonarPropertiesTest.request("a", "b").repository(),
        SonarPropertiesTest.request("a", "b").commit(), Path.of("clone"), elsewhere);
    SonarScannerContainer refusing = container();

    assertThatThrownBy(() -> refusing.scan(request)).isInstanceOf(AnalysisException.class)
        .hasMessageContaining("volume");
  }

  @Test
  void cancellingDestroysTheScannerThatIsRunningAndIsHarmlessOtherwise() {
    container().cancel();
    assertThat(commands).isEmpty();

    answers = command -> {
      if (command.startsWith("run ")) {
        scanner.cancel();
      }
      return OK;
    };
    container().scan(SonarPropertiesTest.request("auteur", "depot"));

    assertThat(commands.stream().filter(command -> command.startsWith("volume rm"))).hasSize(2);
  }
}
