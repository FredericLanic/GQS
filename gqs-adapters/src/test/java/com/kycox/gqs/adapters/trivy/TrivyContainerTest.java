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
package com.kycox.gqs.adapters.trivy;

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

/** Les commandes envoyées à Docker pour Trivy, sans Docker. */
class TrivyContainerTest {

  private static final StepResult OK = new StepResult(0, false, "");

  private final List<String> commands = new ArrayList<>();
  private final List<Map<String, String>> environments = new ArrayList<>();
  private final List<String> warnings = new ArrayList<>();
  private Function<String, StepResult> answers = TrivyContainerTest::counted;
  private TrivyContainer container;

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

  private TrivyContainer container() {
    container = new TrivyContainer(docker, TrivySettings.defaults(), ResourceLimits.DEFAULTS, warnings::add);
    return container;
  }

  private String trivyCommand() {
    return commands.stream().filter(command -> command.startsWith("run ") && command.contains("-trivy "))
        .findFirst().orElseThrow();
  }

  private String databaseCommand() {
    return commands.stream().filter(command -> command.contains("--download-db-only")).findFirst().orElseThrow();
  }

  @Test
  void trivyHasNoNetworkNoRightAndNoWritableFileSystemAndSeesTheDatabaseReadOnly() {
    container().scan(Path.of("clone"));

    assertThat(trivyCommand()).contains("--network none", "--cap-drop ALL", "no-new-privileges", "--read-only",
        "--user 1000:1000", "--memory 4g", "--pids-limit 1024", "--volume gqs-trivy-cache:/cache:ro",
        TrivySettings.defaults().image());
    assertThat(trivyCommand()).doesNotContain("--network host").doesNotContain("--network bridge");
  }

  @Test
  void theDatabaseIsDownloadedByAContainerThatSeesNoRepositoryData() {
    container().scan(Path.of("clone"));

    String download = databaseCommand();
    assertThat(download).contains("--volume gqs-trivy-cache:/cache", "--user 1000:1000", "--cap-drop ALL",
        "--read-only", "image --download-db-only", "--quiet");
    assertThat(download).doesNotContain("--network none").doesNotContain("-glcopy").doesNotContain("clone")
        .doesNotContain("/scan");
  }

  @Test
  void theCacheVolumeIsGivenToTheToolUserByAContainerWithoutNetwork() {
    container().scan(Path.of("clone"));

    String owner = commands.stream().filter(command -> command.contains("-trivy-owner")).findFirst().orElseThrow();
    assertThat(owner).contains("--network none", "--cap-drop ALL", "--cap-add CHOWN", "--entrypoint chown",
        "1000:1000 /cache");
    assertThat(commands.indexOf(owner)).isLessThan(commands.indexOf(databaseCommand()));
  }

  @Test
  void theCopyContainerHasNoNetworkAndOnlyTheRightsItNeeds() {
    container().scan(Path.of("clone"));

    String create = commands.stream().filter(command -> command.startsWith("create ")).findFirst().orElseThrow();
    assertThat(create).contains("--network none", "--user 0", "--cap-drop ALL", "--cap-add CHOWN",
        "--cap-add DAC_OVERRIDE", "--cap-add FOWNER", "no-new-privileges", "--memory 4g", "--pids-limit 1024");
  }

  @Test
  void theRepositoryCannotConfigureOrSilenceTrivy() {
    container().scan(Path.of("clone"));

    assertThat(trivyCommand()).contains("fs ", "--config /scan/trivy.yaml", "--ignorefile /scan/empty",
        "--skip-db-update", "--skip-java-db-update", "--offline-scan", "--scanners vuln",
        "--severity HIGH,CRITICAL", "--exit-code 7", "/scan/src");
    assertThat(trivyCommand()).doesNotContain("--ignore-unfixed");
    assertThat(commands).anyMatch(command -> command.contains("rm -rf /scan/src/.git /scan/src/.trivyignore"
        + " /scan/src/.trivyignore.yaml /scan/src/trivy.yaml /scan/src/trivy.yml"));
  }

  @Test
  void theReportCarriesOnlyTheFailureTheLibraryAndTheSeverity() {
    container().scan(Path.of("clone"));

    assertThat(trivyCommand()).contains("--format template", "--template @/scan/report.tpl");
    assertThat(String.join(" ", commands)).contains(".VulnerabilityID").contains(".PkgName").contains(".Severity")
        .doesNotContain(".Description").doesNotContain(".Title");
  }

  @Test
  void noTokenReachesAnyContainer() {
    container().scan(Path.of("clone"));

    assertThat(environments).allMatch(Map::isEmpty);
    assertThat(String.join(" ", commands)).doesNotContainIgnoringCase("token").doesNotContain("SONAR");
  }

  @Test
  void updatesTheDatabaseThenCopiesThenScansThenDestroysEverythingButTheDatabase() {
    TrivyContainer.Scan scan = container().scan(Path.of("clone"));

    assertThat(commands).extracting(command -> command.split(" ")[0]).containsExactly("run", "run", "volume",
        "create", "cp", "start", "rm", "run", "rm", "rm", "rm", "rm", "volume");
    assertThat(commands.getLast()).startsWith("volume rm --force").doesNotContain("gqs-trivy-cache");
    assertThat(scan.filesCopied()).isEqualTo(12);
    assertThat(warnings).isEmpty();
  }

  @Test
  void noScanHappensIfTheDatabaseCannotBeUpdated() {
    answers = command -> command.contains("--download-db-only") ? new StepResult(1, false, "pas de réseau") : OK;

    assertThatThrownBy(() -> container().scan(Path.of("clone"))).isInstanceOf(AnalysisException.class)
        .hasMessage("La base de vulnérabilités de Trivy n'a pas pu être mise à jour (code 1)."
            + " Vérifiez l'accès au réseau, puis recommencez.");
    assertThat(commands).noneMatch(command -> command.startsWith("cp "));
    assertThat(commands.getLast()).startsWith("volume rm --force");
  }

  @Test
  void aDatabaseUpdateThatTimesOutAsksToCheckTheNetwork() {
    answers = command -> command.contains("--download-db-only") ? new StepResult(-1, true, "") : OK;

    assertThatThrownBy(() -> container().scan(Path.of("clone"))).isInstanceOf(AnalysisException.class)
        .hasMessageContaining("dépassé sa durée maximale").hasMessageContaining("Vérifiez l'accès au réseau");
  }

  @Test
  void destroysEverythingEvenWhenTheScanFails() {
    answers = command -> command.startsWith("run ") && command.contains("-trivy ")
        ? new StepResult(1, false, "boom") : counted(command);

    TrivyContainer.Scan scan = container().scan(Path.of("clone"));

    assertThat(scan.result().exitCode()).isEqualTo(1);
    assertThat(commands.getLast()).startsWith("volume rm --force");
  }

  @Test
  void explainsASetupThatFailed() {
    answers = command -> command.startsWith("volume create") ? new StepResult(1, false, "plus de place") : OK;

    assertThatThrownBy(() -> container().scan(Path.of("clone"))).isInstanceOf(AnalysisException.class)
        .hasMessage("Trivy impossible à préparer (docker volume, code 1).");
    assertThat(commands.getLast()).startsWith("volume rm --force");
  }

  @Test
  void cancelDestroysTheRunningScanOnly() {
    container().cancel();
    assertThat(commands).isEmpty();

    answers = command -> {
      if (command.startsWith("run ") && command.contains("-trivy ")) {
        container.cancel();
      }
      return counted(command);
    };
    container().scan(Path.of("clone"));

    // Une fois par le nettoyage final, une fois par l'annulation.
    assertThat(commands.stream().filter(command -> command.startsWith("volume rm")).count()).isEqualTo(2);
  }
}
