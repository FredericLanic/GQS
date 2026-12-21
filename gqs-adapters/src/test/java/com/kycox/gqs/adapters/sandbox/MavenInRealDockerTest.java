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

import com.kycox.gqs.adapters.detection.MavenProjectDetector;
import com.kycox.gqs.adapters.maven.MavenBuildRecipe;
import com.kycox.gqs.adapters.docker.RealDocker;
import com.kycox.gqs.core.BuildProject;
import com.kycox.gqs.core.BuildResult;
import com.kycox.gqs.core.BuildStatus;
import com.kycox.gqs.core.BuiltProject;
import com.kycox.gqs.core.ProjectDescription;
import com.kycox.gqs.core.StepResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * De bout en bout : détection du Java, image, bac à sable et recette, sur un petit projet Maven que l'on demande en
 * Java 21 puis en Java 17.
 */
class MavenInRealDockerTest {

  private static final String IMAGE_NAME = "gqs-maven";
  private static final Path SAMPLE = Path.of("src", "test", "resources", "sample-maven");

  @TempDir
  Path work;

  @ParameterizedTest
  @ValueSource(ints = {21, 17})
  void buildsAndTestsASampleProjectWithoutNetworkInTheJavaItAsksFor(int java) throws IOException {
    assumeTrue(RealDocker.runsLinuxContainers(), "Docker absent : build non essayé");
    StepResult image = RealDocker.run(Duration.ofMinutes(10), "build", "--build-arg", "JDK=" + java,
        "--tag", IMAGE_NAME + ":" + java, Path.of("..", "infra", "sandbox").toString());
    assertThat(image.succeeded()).as(image.output()).isTrue();
    Path sources = sampleAskingForJava(java);
    ProjectDescription project = new MavenProjectDetector().detect(sources);
    List<String> warnings = new ArrayList<>();
    DockerSandbox sandbox = new DockerSandbox(IMAGE_NAME, ResourceLimits.DEFAULTS, warnings::add);

    BuildResult result;
    try (BuiltProject built = new BuildProject(sandbox, new MavenBuildRecipe()).build(sources, project)) {
      result = built.result();
    }

    assertThat(project.java().version()).isEqualTo(java);
    assertThat(result.status()).as(result.output()).isEqualTo(BuildStatus.SUCCEEDED);
    assertThat(result.output()).contains("Tests run: 1, Failures: 0");
    assertThat(warnings).isEmpty();
  }

  private Path sampleAskingForJava(int java) throws IOException {
    Path copy = work.resolve("sample-" + java);
    try (Stream<Path> files = Files.walk(SAMPLE)) {
      for (Path file : files.toList()) {
        Path target = copy.resolve(SAMPLE.relativize(file).toString());
        if (Files.isDirectory(file)) {
          Files.createDirectories(target);
        } else {
          Files.writeString(target, Files.readString(file)
              .replace("<maven.compiler.release>21<", "<maven.compiler.release>" + java + "<"));
        }
      }
    }
    return copy;
  }
}
