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
package com.kycox.gqs.adapters.spotbugs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.kycox.gqs.adapters.docker.RealDocker;
import com.kycox.gqs.adapters.sandbox.DockerBuildOutputs;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.CodeFinding;
import com.kycox.gqs.core.CodeFindings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Le vrai SpotBugs, avec un vrai Docker. Sauté s'il n'y a pas de Docker ou si l'image {@code gqs-spotbugs} n'a pas été
 * construite (docker build -t gqs-spotbugs:4.10.5-1.14.0 infra/spotbugs). Le « build » est un volume où l'on met des
 * classes compilées sur place, comme le ferait le bac à sable.
 */
class SpotBugsRealDockerTest {

  private static final Duration TIMEOUT = Duration.ofMinutes(5);
  private static final SpotBugsSettings SETTINGS = SpotBugsSettings.defaults();

  private static final String VULNERABLE = """
      import java.sql.Connection;
      import java.sql.ResultSet;
      import java.sql.SQLException;
      import java.sql.Statement;
      public class Dao {
        public ResultSet find(Connection connection, String name) throws SQLException {
          Statement statement = connection.createStatement();
          return statement.executeQuery("SELECT * FROM users WHERE name = '" + name + "'");
        }
        public void run(String command) throws Exception {
          Runtime.getRuntime().exec(command);
        }
      }
      """;
  private static final String HARMLESS = """
      public class Harmless {
        public int twice(int value) {
          return value * 2;
        }
      }
      """;

  @TempDir
  Path work;

  private final List<String> volumes = new ArrayList<>();

  private static void requireImage() {
    assumeTrue(RealDocker.runsLinuxContainers(), "Docker absent : SpotBugs non essayé");
    assumeTrue(RealDocker.run(TIMEOUT, "image", "inspect", SETTINGS.image()).succeeded(),
        "Image gqs-spotbugs non construite : SpotBugs non essayé");
  }

  /** Un volume de build : les classes de ce code, compilées ici, mises dans {@code src/target/classes}. */
  private String buildWith(String className, String code) throws IOException {
    Path sources = Files.createDirectories(work.resolve("java-" + className));
    Path classes = Files.createDirectories(work.resolve("classes-" + className));
    Files.writeString(sources.resolve(className + ".java"), code);
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    assertThat(compiler.run(null, null, null, "-d", classes.toString(),
        sources.resolve(className + ".java").toString())).isZero();
    String volume = "gqs-spotbugs-test-" + System.nanoTime();
    volumes.add(volume);
    assertThat(RealDocker.run(TIMEOUT, "volume", "create", volume).succeeded()).isTrue();
    String helper = volume + "-helper";
    assertThat(RealDocker.run(TIMEOUT, "run", "--rm", "--volume", volume + ":/build", "--user", "0",
        "--entrypoint", "mkdir", SETTINGS.image(), "-p", "/build/src/target/classes").succeeded()).isTrue();
    assertThat(RealDocker.run(TIMEOUT, "create", "--name", helper, "--volume", volume + ":/build",
        "--entrypoint", "true", SETTINGS.image()).succeeded()).isTrue();
    try {
      assertThat(RealDocker.run(TIMEOUT, "cp", classes + "/.", helper + ":/build/src/target/classes")
          .succeeded()).isTrue();
    } finally {
      RealDocker.run(TIMEOUT, "rm", "--force", helper);
    }
    return volume;
  }

  private void cleanUp() {
    volumes.forEach(volume -> RealDocker.run(TIMEOUT, "volume", "rm", "--force", volume));
  }

  private static SpotBugsCodeScanner scanner(List<String> warnings) {
    return SpotBugsCodeScanner.create(SETTINGS, new ResourceLimits("2g", 2, 512), warnings::add);
  }

  @Test
  void findsTheSecurityProblemsOfACompiledClassAndOnlyThose() throws IOException {
    requireImage();
    List<String> warnings = new ArrayList<>();
    try {
      CodeFindings findings = scanner(warnings).scan(new DockerBuildOutputs(buildWith("Dao", VULNERABLE)));

      assertThat(findings.hasProblems()).isTrue();
      assertThat(findings.classesRead()).isEqualTo(1);
      assertThat(findings.examples()).extracting(CodeFinding::type)
          .contains("SQL_INJECTION_JDBC", "COMMAND_INJECTION")
          // Seule la catégorie sécurité compte : pas de style ni de mauvaise pratique.
          .doesNotContain("THROWS_METHOD_THROWS_CLAUSE_BASIC_EXCEPTION");
      assertThat(findings.examples()).anyMatch(finding -> finding.location().matches("Dao:[0-9]+"));
      assertThat(warnings).isEmpty();
    } finally {
      cleanUp();
    }
  }

  @Test
  void aHarmlessClassPassesAndIsCounted() throws IOException {
    requireImage();
    try {
      CodeFindings findings = scanner(new ArrayList<>()).scan(new DockerBuildOutputs(buildWith("Harmless", HARMLESS)));

      assertThat(findings).isEqualTo(CodeFindings.none(1));
    } finally {
      cleanUp();
    }
  }

  @Test
  void aBuildWithoutClassesReadsNothing() {
    requireImage();
    String volume = "gqs-spotbugs-test-" + System.nanoTime();
    volumes.add(volume);
    try {
      assertThat(RealDocker.run(TIMEOUT, "volume", "create", volume).succeeded()).isTrue();

      CodeFindings findings = scanner(new ArrayList<>()).scan(new DockerBuildOutputs(volume));

      assertThat(findings).isEqualTo(CodeFindings.none(0));
    } finally {
      cleanUp();
    }
  }

  @Test
  void theContainerIsDestroyedAfterwards() throws IOException {
    requireImage();
    try {
      scanner(new ArrayList<>()).scan(new DockerBuildOutputs(buildWith("Harmless", HARMLESS)));

      assertThat(RealDocker.run(TIMEOUT, "ps", "--all", "--filter", "name=-spotbugs", "--format", "{{.Names}}")
          .output().strip()).isEmpty();
    } finally {
      cleanUp();
    }
  }
}
