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
package com.kycox.gqs.adapters.gitleaks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.adapters.docker.DockerCli;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.StepResult;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** Les commandes envoyées à Docker pour Gitleaks, sans Docker. */
class GitleaksContainerTest {

  private static final StepResult OK = new StepResult(0, false, "");

  private final List<String> commands = new ArrayList<>();
  private final List<Map<String, String>> environments = new ArrayList<>();
  private final List<String> warnings = new ArrayList<>();
  private Function<String, StepResult> answers = GitleaksContainerTest::counted;
  private GitleaksContainer container;

  private final DockerCli docker = (arguments, environment, timeout) -> {
    String command = String.join(" ", arguments);
    commands.add(command);
    environments.add(environment);
    return answers.apply(command);
  };

  /** La préparation écrit le nombre de fichiers copiés. */
  private static StepResult counted(String command) {
    return command.startsWith("start ") ? new StepResult(0, false, "12\n") : OK;
  }

  private GitleaksContainer container() {
    container = new GitleaksContainer(docker, GitleaksSettings.defaults(), ResourceLimits.DEFAULTS, warnings::add);
    return container;
  }

  private String gitleaksCommand() {
    return commands.stream().filter(command -> command.startsWith("run ")).findFirst().orElseThrow();
  }

  @Test
  void gitleaksHasNoNetworkNoRightAndNoWritableFileSystem() {
    container().scan(Path.of("clone"));

    assertThat(gitleaksCommand()).contains("--network none", "--user 1000:1000", "--cap-drop ALL",
        "no-new-privileges", "--read-only", "--memory 4g", "--pids-limit 1024", ":/scan:ro")
        .contains(GitleaksSettings.defaults().image());
  }

  @Test
  void copySourcesGivesTheNumberOfFilesCopied() {
    assertThat(container().copySources("gqs-x", Path.of("clone"), "alpine:3")).isEqualTo(12);
  }

  @Test
  void theCopyContainerHasNoNetworkAndOnlyTheRightsItNeeds() {
    container().scan(Path.of("clone"));

    String create = commands.stream().filter(command -> command.startsWith("create ")).findFirst().orElseThrow();
    assertThat(create).contains("--network none", "--user 0", "--cap-drop ALL", "--cap-add CHOWN",
        "--cap-add DAC_OVERRIDE", "--cap-add FOWNER", "no-new-privileges", "--memory 4g", "--pids-limit 1024");
  }

  @Test
  void theRepositoryCannotConfigureOrSilenceGitleaks() {
    container().scan(Path.of("clone"));

    assertThat(gitleaksCommand()).contains("dir /scan/src", "--config /scan/gqs.toml",
        "--gitleaks-ignore-path /scan/empty", "--ignore-gitleaks-allow", "--exit-code 2");
    assertThat(commands).anyMatch(command -> command.contains("rm -rf /scan/src/.git /scan/src/.gitleaks.toml"
        + " /scan/src/.gitleaksignore"));
  }

  @Test
  void theReportNeverCarriesTheSecret() {
    container().scan(Path.of("clone"));

    assertThat(gitleaksCommand()).contains("--redact", "--report-format template", "--report-path -");
    assertThat(String.join(" ", commands)).doesNotContain(".Secret").doesNotContain(".Match");
  }

  @Test
  void noTokenReachesAnyContainer() {
    container().scan(Path.of("clone"));

    assertThat(environments).allMatch(Map::isEmpty);
    assertThat(String.join(" ", commands)).doesNotContainIgnoringCase("token").doesNotContain("SONAR");
  }

  @Test
  void copiesTheSourcesThenScansThenDestroysEverything() {
    container().scan(Path.of("clone"));

    assertThat(commands).extracting(command -> command.split(" ")[0]).containsExactly("volume", "create", "cp",
        "start", "rm", "run", "rm", "rm", "volume");
    assertThat(commands.getLast()).startsWith("volume rm --force");
    assertThat(warnings).isEmpty();
  }

  @Test
  void destroysEverythingEvenWhenTheScanFails() {
    answers = command -> command.startsWith("run ") ? new StepResult(1, false, "boom") : counted(command);

    GitleaksContainer.Scan scan = container().scan(Path.of("clone"));

    assertThat(scan.result().exitCode()).isEqualTo(1);
    assertThat(scan.filesCopied()).isEqualTo(12);
    assertThat(commands.getLast()).startsWith("volume rm --force");
  }

  @Test
  void explainsASetupThatFailed() {
    answers = command -> command.startsWith("volume create") ? new StepResult(1, false, "plus de place") : OK;

    assertThatThrownBy(() -> container().scan(Path.of("clone"))).isInstanceOf(AnalysisException.class)
        .hasMessage("Gitleaks impossible à préparer (docker volume, code 1).");
    assertThat(commands.getLast()).startsWith("volume rm --force");
  }

  @Test
  void aLeftoverIsOnlyAWarning() {
    answers = command -> command.startsWith("volume rm") ? new StepResult(1, false, "occupé") : counted(command);

    container().scan(Path.of("clone"));

    assertThat(warnings).isNotEmpty().allMatch(warning -> warning.contains("volume rm") && warning.contains("occupé"));
  }

  @Test
  void cancelDestroysTheRunningScanOnly() {
    container().cancel();
    assertThat(commands).isEmpty();

    answers = command -> {
      if (command.startsWith("run ")) {
        container.cancel();
      }
      return counted(command);
    };
    container().scan(Path.of("clone"));

    // Une fois par le nettoyage final, une fois par l'annulation.
    assertThat(commands.stream().filter(command -> command.startsWith("volume rm")).count()).isEqualTo(2);
  }
}
