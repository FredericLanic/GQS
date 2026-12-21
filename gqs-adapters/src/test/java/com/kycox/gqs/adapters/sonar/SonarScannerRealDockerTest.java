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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.kycox.gqs.adapters.docker.ProcessDockerCli;
import com.kycox.gqs.adapters.docker.RealDocker;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.StepResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * La copie des sources d'origine, essayée avec un vrai Docker (image {@code alpine:3} à la place du scanner, qui est
 * lourd). Sautée s'il n'y a pas de Docker ; la CI en a un.
 */
class SonarScannerRealDockerTest {

  private static final Duration TIMEOUT = Duration.ofMinutes(5);

  @TempDir
  private Path clone;

  @Test
  void copiesTheSourcesWithoutGitNorTheRootPropertiesAndGivesThemToTheScannerUser() throws IOException {
    assumeTrue(RealDocker.runsLinuxContainers(), "Docker absent : copie non essayée");
    Files.createDirectories(clone.resolve(".git"));
    Files.writeString(clone.resolve(".git").resolve("config"), "[core]");
    Files.writeString(clone.resolve("sonar-project.properties"), "sonar.host.url=http://pirate.example");
    Files.createDirectories(clone.resolve("module"));
    Files.writeString(clone.resolve("module").resolve("sonar-project.properties"), "sonar.exclusions=**");
    Files.writeString(clone.resolve("module").resolve("Main.java"), "class Main {}");
    List<String> warnings = new ArrayList<>();
    SonarScannerContainer scanner = new SonarScannerContainer(new ProcessDockerCli(List.of("docker")),
        SonarSettings.defaults(), new SonarToken("squ_inutile"), new ResourceLimits("256m", 1, 64), warnings::add);
    String name = "gqs-test" + System.nanoTime();

    try {
      scanner.copySources(name, clone, "alpine:3");

      StepResult seen = RealDocker.run(TIMEOUT, "run", "--rm", "--network", "none", "--volume",
          name + "-scan:/scan:ro", "alpine:3", "sh", "-c",
          "find /scan -exec stat -c '%n %u' {} + | sort; cat /scan/src/module/Main.java");
      assertThat(seen.output()).contains("/scan/src/module/Main.java 1000", "/scan/empty.properties 1000",
          "class Main {}");
      assertThat(seen.output()).doesNotContain(".git").doesNotContain("/scan/src/sonar-project.properties");
    } finally {
      scanner.destroy(name);
    }

    assertThat(RealDocker.run(TIMEOUT, "volume", "inspect", name + "-scan").succeeded()).isFalse();
    assertThat(warnings).isEmpty();
  }
}
