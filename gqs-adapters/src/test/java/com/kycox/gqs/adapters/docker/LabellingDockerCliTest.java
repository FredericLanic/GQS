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
package com.kycox.gqs.adapters.docker;

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.adapters.program.Runner;
import com.kycox.gqs.core.StepResult;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LabellingDockerCliTest {

  private static final String LABELS = "--label com.kycox.gqs.home=home --label com.kycox.gqs.pid=42"
      + " --label com.kycox.gqs.started=2026-12-29T08:00:00Z";

  private static final Runner CREATOR = new Runner(42, Instant.parse("2026-12-29T08:00:00Z"));

  private final AtomicReference<List<String>> received = new AtomicReference<>();
  private final AtomicReference<Map<String, String>> environment = new AtomicReference<>();
  private final DockerCli docker = new LabellingDockerCli((arguments, variables, timeout) -> {
    received.set(arguments);
    environment.set(variables);
    return new StepResult(0, false, "");
  }, () -> new Owner(CREATOR, Optional.of("home")));

  @ParameterizedTest
  @ValueSource(strings = {"run", "create", "volume create", "network create"})
  void labelsEverythingItCreates(String command) {
    run(command + " --name x image create");

    assertThat(String.join(" ", received.get())).isEqualTo(command + " " + LABELS + " --name x image create");
  }

  @ParameterizedTest
  @ValueSource(strings = {"volume rm create", "network connect net run", "rm --force run", "cp a create:/b",
      "start --attach create", "image inspect run"})
  void leavesTheOtherCommandsAlone(String command) {
    run(command);

    assertThat(String.join(" ", received.get())).isEqualTo(command);
  }

  @Test
  void passesTheEnvironmentWithoutTouchingIt() {
    docker.run(List.of("run", "--env", "NAME", "image"), Map.of("NAME", "value"), Duration.ofSeconds(1));

    assertThat(environment.get()).isEqualTo(Map.of("NAME", "value"));
    assertThat(received.get()).noneMatch(argument -> argument.contains("value"));
  }

  @Test
  void putsNoHomeLabelWhenTheHomeIsUnknown() {
    assertThat(new Owner(CREATOR, Optional.empty()).labels()).containsExactly("--label", "com.kycox.gqs.pid=42",
        "--label", "com.kycox.gqs.started=2026-12-29T08:00:00Z");
  }

  @Test
  void looksForItsOwnerOnlyWhenItCreatesSomething() {
    DockerCli lazy = new LabellingDockerCli((arguments, variables, timeout) -> new StepResult(0, false, ""), () -> {
      throw new AssertionError("créateur lu pour rien");
    });

    assertThat(lazy.run(List.of("ps"), Duration.ofSeconds(1)).succeeded()).isTrue();
  }

  private void run(String command) {
    docker.run(List.of(command.split(" ")), Duration.ofSeconds(1));
  }
}
