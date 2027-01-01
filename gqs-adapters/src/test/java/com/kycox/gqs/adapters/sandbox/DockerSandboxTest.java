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
package com.kycox.gqs.adapters.sandbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.core.BuildStep;
import com.kycox.gqs.core.JavaRuntime;
import com.kycox.gqs.core.NetworkAccess;
import com.kycox.gqs.core.SandboxException;
import com.kycox.gqs.core.SandboxSession;
import com.kycox.gqs.core.StepResult;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Les commandes envoyées à Docker, et les réactions à ses réponses, sans Docker. */
class DockerSandboxTest {

  private static final StepResult OK = new StepResult(0, false, "");

  private final List<String> commands = new ArrayList<>();
  private final List<String> warnings = new ArrayList<>();
  private Function<String, StepResult> answers = command -> OK;

  private final DockerSandbox sandbox = new DockerSandbox((arguments, environment, timeout) -> {
    String command = String.join(" ", arguments);
    commands.add(command);
    return answers.apply(command);
  }, java -> "tools:" + java.version(), ResourceLimits.DEFAULTS, warnings::add);

  @Test
  void createsNothingBeforeTheFirstStep() {
    sandbox.open(Path.of("sources"), JavaRuntime.JAVA_21).close();

    assertThat(commands).isEmpty();
  }

  @Test
  void preparesAClosedNetworkWithItsProxyAndACopyOfTheSources() {
    run(NetworkAccess.NONE);

    assertThat(commands).hasSize(11);
    assertThat(commands.get(1)).startsWith("network create --internal gqs-");
    assertThat(commands.get(2)).contains(DockerSandboxSession.PROXY_IMAGE, "acl depots dstdomain");
    assertThat(commands.get(6)).startsWith("cp " + Path.of("sources").toAbsolutePath() + "/. ");
  }

  @Test
  void givesTheVolumeOfTheBuildOnceAStepHasRun() {
    SandboxSession session = sandbox.open(Path.of("sources"), JavaRuntime.JAVA_21);
    assertThatThrownBy(session::outputs).isInstanceOf(SandboxException.class);

    session.run(step());

    DockerBuildOutputs outputs = (DockerBuildOutputs) session.outputs();
    assertThat(commands.getFirst()).isEqualTo("volume create " + outputs.volume());
  }

  @Test
  void runsTheStepsInTheImageOfTheJavaOfTheProject() {
    SandboxSession session = sandbox.open(Path.of("sources"), JavaRuntime.JAVA_17);
    session.run(step());

    assertThat(stepCommand()).endsWith("--entrypoint mvn tools:17");
  }

  @Test
  void runsAStepWithoutNetworkNorPrivileges() {
    run(NetworkAccess.NONE);

    assertThat(stepCommand())
        .contains("--network none", "--user 1000:1000", "--cap-drop ALL", "no-new-privileges", "--read-only")
        .contains("--memory 4g", "--cpus 4", "--pids-limit 1024")
        .endsWith("--entrypoint mvn tools:21 -B verify")
        .doesNotContain("PROXY");
  }

  @Test
  void leadsADownloadStepThroughTheProxy() {
    run(NetworkAccess.DEPENDENCIES_ONLY);

    assertThat(stepCommand())
        .containsPattern("--network gqs-\\w+-net")
        .contains("HTTPS_PROXY=http://gqs-proxy:3128");
  }

  @Test
  void removesTheContainerOfAStepThatLastsTooLong() {
    answers = command -> command.startsWith("run --name") ? new StepResult(137, true, "") : OK;

    StepResult result = run(NetworkAccess.NONE);

    assertThat(result.timedOut()).isTrue();
    assertThat(commands.getLast()).matches("rm --force --volumes gqs-\\w+-step");
  }

  @Test
  void tellsADockerFailureFromAFailureOfTheCode() {
    answers = command -> command.startsWith("run --name") ? new StepResult(125, false, "no daemon") : OK;

    assertThatThrownBy(() -> run(NetworkAccess.NONE))
        .isInstanceOf(SandboxException.class)
        .hasMessageContaining("no daemon");
  }

  @Test
  void keepsAsAResultTheDockerFailureCodeThatTheStepItselfGave() {
    answers = command -> {
      if (command.startsWith("run --name")) {
        return new StepResult(125, false, "build output");
      }
      return command.startsWith("container inspect") ? new StepResult(0, false, "exited 125\n") : OK;
    };

    StepResult result = run(NetworkAccess.NONE);

    assertThat(result.exitCode()).isEqualTo(125);
    assertThat(commands.getLast()).matches("rm --force --volumes gqs-\\w+-step");
  }

  /** Un conteneur créé mais jamais démarré porte aussi un code : ce n'est pas celui du dépôt. */
  @ParameterizedTest
  @CsvSource({"0,created 125", "1,no such container"})
  void seesADockerFailureInAStepThatNeverRan(int inspectCode, String state) {
    answers = command -> {
      if (command.startsWith("run --name")) {
        return new StepResult(125, false, "no daemon");
      }
      return command.startsWith("container inspect") ? new StepResult(inspectCode, false, state) : OK;
    };

    assertThatThrownBy(() -> run(NetworkAccess.NONE)).isInstanceOf(SandboxException.class);
  }

  @Test
  void cleansUpWhenTheSandboxCannotBePrepared() {
    answers = command -> command.startsWith("cp") ? new StepResult(1, false, "disk full") : OK;

    assertThatThrownBy(() -> {
      try (SandboxSession session = sandbox.open(Path.of("sources"), JavaRuntime.JAVA_21)) {
        session.run(step());
      }
    })
        .isInstanceOf(SandboxException.class)
        .hasMessageContaining("disk full");
    assertThat(commands.getLast()).startsWith("volume rm --force gqs-");
  }

  @Test
  void onlyWarnsWhenSomethingCannotBeRemoved() {
    SandboxSession session = sandbox.open(Path.of("sources"), JavaRuntime.JAVA_21);
    session.run(step());
    answers = command -> command.startsWith("volume rm") ? new StepResult(1, false, "in use") : OK;

    session.close();

    assertThat(warnings).singleElement().asString().contains("volume rm", "in use");
  }

  @Test
  void runsNothingOnceDestroyed() {
    SandboxSession session = sandbox.open(Path.of("sources"), JavaRuntime.JAVA_21);
    session.close();
    BuildStep step = step();

    assertThatThrownBy(() -> session.run(step)).isInstanceOf(SandboxException.class);
    assertThat(commands).isEmpty();
  }

  @Test
  void createsNothingMoreWhenDestroyedDuringThePreparation() {
    SandboxSession session = sandbox.open(Path.of("sources"), JavaRuntime.JAVA_21);
    answers = command -> {
      if (command.startsWith("cp")) {
        session.close();
      }
      return OK;
    };
    BuildStep step = step();

    assertThatThrownBy(() -> session.run(step)).isInstanceOf(SandboxException.class);
    assertThat(commands).noneMatch(command -> command.startsWith("start"));
    assertThat(commands.getLast()).startsWith("volume rm --force gqs-");
  }

  private StepResult run(NetworkAccess network) {
    SandboxSession session = sandbox.open(Path.of("sources"), JavaRuntime.JAVA_21);
    return session.run(new BuildStep(List.of("mvn", "-B", "verify"), network, Duration.ofMinutes(1)));
  }

  private String stepCommand() {
    return commands.stream().filter(command -> command.startsWith("run --name")).findFirst().orElseThrow();
  }

  private static BuildStep step() {
    return new BuildStep(List.of("mvn"), NetworkAccess.NONE, Duration.ofMinutes(1));
  }
}
