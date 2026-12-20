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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.kycox.gqs.adapters.maven.MavenBuildRecipe;
import com.kycox.gqs.core.BuildProject;
import com.kycox.gqs.core.BuildResult;
import com.kycox.gqs.core.BuildStatus;
import com.kycox.gqs.core.StepResult;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** De bout en bout : l'image, le bac à sable et la recette, sur un petit projet Maven. */
class MavenInRealDockerTest {

  private static final String IMAGE = "gqs-maven:21";

  @Test
  void buildsAndTestsASampleProjectWithoutNetwork() {
    assumeTrue(RealDocker.runsLinuxContainers(), "Docker absent : build non essayé");
    StepResult image = RealDocker.run(Duration.ofMinutes(10),
        "build", "--tag", IMAGE, Path.of("..", "infra", "sandbox").toString());
    assertThat(image.succeeded()).as(image.output()).isTrue();
    List<String> warnings = new ArrayList<>();
    DockerSandbox sandbox = new DockerSandbox(IMAGE, ResourceLimits.DEFAULTS, warnings::add);

    BuildResult result = new BuildProject(sandbox, new MavenBuildRecipe())
        .build(Path.of("src", "test", "resources", "sample-maven"));

    assertThat(result.status()).as(result.output()).isEqualTo(BuildStatus.SUCCEEDED);
    assertThat(result.output()).contains("Tests run: 1, Failures: 0");
    assertThat(warnings).isEmpty();
  }
}
