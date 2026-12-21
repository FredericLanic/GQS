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
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BuildProjectTest {

  private static final Path SOURCES = Path.of("work");
  private static final BuildStep VERIFY =
      new BuildStep(List.of("mvn", "verify"), NetworkAccess.NONE, Duration.ofMinutes(1));

  private static final BuildOutputs OUTPUTS = new BuildOutputs() {
  };

  private final List<String> events = new ArrayList<>();

  private static final ProjectDescription PROJECT =
      new ProjectDescription(JavaRuntime.JAVA_25, DetectionSource.POM, List.of());

  private final Sandbox sandbox = (sources, java) -> {
    events.add("open " + sources + " " + java);
    return new SandboxSession() {
      @Override
      public StepResult run(BuildStep step) {
        events.add("run " + String.join(" ", step.command()));
        return new StepResult(0, false, "BUILD SUCCESS");
      }

      @Override
      public BuildOutputs outputs() {
        return OUTPUTS;
      }

      @Override
      public void close() {
        events.add("close");
      }
    };
  };

  @Test
  void keepsTheSandboxOpenUntilTheBuiltProjectIsClosed() {
    BuildRecipe recipe = (session, project) -> new BuildResult(BuildStatus.SUCCEEDED, session.run(VERIFY).output());

    try (BuiltProject built = new BuildProject(sandbox, recipe).build(SOURCES, PROJECT)) {
      assertThat(built.result()).isEqualTo(new BuildResult(BuildStatus.SUCCEEDED, "BUILD SUCCESS"));
      assertThat(built.outputs()).isSameAs(OUTPUTS);
      assertThat(events).containsExactly("open work JAVA_25", "run mvn verify");
    }

    assertThat(events).containsExactly("open work JAVA_25", "run mvn verify", "close");
  }

  @Test
  void destroysTheSandboxEvenWhenTheRecipeFails() {
    BuildRecipe recipe = (session, project) -> {
      throw new SandboxException("Docker ne répond pas.", new IllegalStateException());
    };
    BuildProject builder = new BuildProject(sandbox, recipe);

    assertThatThrownBy(() -> builder.build(SOURCES, PROJECT)).isInstanceOf(SandboxException.class);
    assertThat(events).containsExactly("open work JAVA_25", "close");
  }
}
