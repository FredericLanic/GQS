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
    String build = "gqs-test-build" + System.nanoTime();
    assertThat(RealDocker.run(TIMEOUT, "run", "--rm", "--volume", build + ":/build", "alpine:3", "sh", "-c",
        "mkdir -p /build/src/module/target/coverage /build/src/other/coverage"
            + " && printf 'TN:\\nSF:src/a.ts\\nDA:1,1\\nend_of_record\\nSF:/etc/passwd\\nDA:1,1\\nend_of_record\\n"
            + "SF:../../x.ts\\nDA:1,1\\nend_of_record\\nSF:src/b.ts\\nDA:2,0\\nend_of_record\\n'"
            + " > /build/src/module/target/coverage/lcov.info"
            + " && printf 'SF:src/c.ts\\nend_of_record\\n' > /build/src/other/coverage/lcov.info"
            + " && mkdir -p /build/src/other/target/coverage && ln -s /etc/passwd /build/src/other/target/coverage/lcov.info").succeeded()).isTrue();
    List<String> warnings = new ArrayList<>();
    SonarScannerContainer scanner = new SonarScannerContainer(new ProcessDockerCli(List.of("docker")),
        SonarSettings.defaults(), new SonarToken("squ_inutile"), new ResourceLimits("256m", 1, 64), warnings::add);
    String name = "gqs-test" + System.nanoTime();

    try {
      scanner.copySources(name, clone, "alpine:3", List.of("module", "other"), build);

      StepResult seen = RealDocker.run(TIMEOUT, "run", "--rm", "--network", "none", "--volume",
          name + "-scan:/scan:ro", "alpine:3", "sh", "-c",
          "find /scan -exec stat -c '%n %u' {} + | sort; cat /scan/src/module/Main.java /scan/tsconfig.gqs.json"
              + " /scan/lcov.info");
      assertThat(seen.output()).contains("/scan/src/module/Main.java 1000", "/scan/empty.properties 1000",
          "/scan/tsconfig.gqs.json 1000", "/scan/lcov.info 1000", "class Main {}",
          "\"include\": [\"src/module/src/**/*\", \"src/other/src/**/*\"]",
          "SF:module/src/a.ts", "SF:module/src/b.ts", "SF:other/src/c.ts");
      assertThat(seen.output()).doesNotContain("root:x").doesNotContain("/etc/passwd").doesNotContain("x.ts");
      assertThat(seen.output()).doesNotContain(".git").doesNotContain("/scan/src/sonar-project.properties");
    } finally {
      scanner.destroy(name);
      RealDocker.run(TIMEOUT, "volume", "rm", "--force", build);
    }

    assertThat(RealDocker.run(TIMEOUT, "volume", "inspect", name + "-scan").succeeded()).isFalse();
    assertThat(warnings).isEmpty();
  }

  /** La coupe du script de préparation, et ce qu'y ajoutent le saut de ligne final et les préfixes de module. */
  private static final int COVERAGE_CAP = 8_388_608;
  private static final int COVERAGE_MARGIN = 300;

  @Test
  void keepsTheCoverageOfTheNextModuleWhateverTheFileBeforeIt() {
    assumeTrue(RealDocker.runsLinuxContainers(), "Docker absent : couverture non essayée");
    // « big » dépasse la coupe et n'a pas de saut de ligne final ; « cut » s'arrête en plein enregistrement, une fois
    // avec un chemin sûr, une fois avec un chemin piégé ; « next » doit rester intact.
    String build = "gqs-test-build" + System.nanoTime();
    SonarScannerContainer scanner = new SonarScannerContainer(new ProcessDockerCli(List.of("docker")),
        SonarSettings.defaults(), new SonarToken("squ_inutile"), new ResourceLimits("256m", 1, 64), warning -> { });
    String name = "gqs-test" + System.nanoTime();

    try {
      assertThat(RealDocker.run(TIMEOUT, "run", "--rm", "--volume", build + ":/build", "alpine:3", "sh", "-c",
          "mkdir -p /build/src/big/coverage /build/src/cut/coverage /build/src/cut/target/coverage"
              + " /build/src/next/coverage"
              + " && head -c 9000000 /dev/zero | tr '\\0' a > /build/src/big/coverage/lcov.info"
              + " && printf 'SF:src/a.ts\\nDA:1,1' > /build/src/cut/coverage/lcov.info"
              + " && printf 'SF:/etc/passwd\\nDA:1,1' > /build/src/cut/target/coverage/lcov.info"
              + " && printf 'SF:src/n.ts\\nend_of_record\\n' > /build/src/next/coverage/lcov.info").succeeded())
          .isTrue();
      scanner.copySources(name, clone, "alpine:3", List.of("big", "cut", "next"), build);

      StepResult seen = RealDocker.run(TIMEOUT, "run", "--rm", "--network", "none", "--volume",
          name + "-scan:/scan:ro", "alpine:3", "sh", "-c",
          "grep -e '^SF:' -e '^end_of_record' /scan/lcov.info | cut -c1-40; size=$(wc -c < /scan/lcov.info);"
              + " [ \"$size\" -gt " + COVERAGE_CAP + " ] && echo above-cap;"
              + " [ \"$size\" -lt " + (COVERAGE_CAP + COVERAGE_MARGIN) + " ] && echo below-limit");
      assertThat(seen.output()).contains("SF:cut/src/a.ts", "SF:next/src/n.ts", "end_of_record", "above-cap",
          "below-limit").doesNotContain("passwd");
    } finally {
      scanner.destroy(name);
      RealDocker.run(TIMEOUT, "volume", "rm", "--force", build);
    }
  }
}
