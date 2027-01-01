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

import com.kycox.gqs.adapters.docker.ProcessDockerCli;
import com.kycox.gqs.adapters.docker.RealDocker;
import com.kycox.gqs.core.BuildStep;
import com.kycox.gqs.core.JavaRuntime;
import com.kycox.gqs.core.NetworkAccess;
import com.kycox.gqs.core.SandboxException;
import com.kycox.gqs.core.SandboxSession;
import com.kycox.gqs.core.StepResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Les protections, essayées avec un vrai Docker. Sauté s'il n'y en a pas ; la CI en a un. */
class DockerSandboxRealDockerTest {

  private static final List<String> WARNINGS = new ArrayList<>();

  @TempDir
  private static Path sources;

  private static SandboxSession session;

  @BeforeAll
  static void openOneSandboxForAllTests() throws IOException {
    assumeTrue(RealDocker.runsLinuxContainers(), "Docker absent : protections non essayées");
    Files.writeString(sources.resolve("hello.txt"), "bonjour");
    session = new DockerSandbox(new ProcessDockerCli(List.of("docker")), java -> "alpine:3",
        new ResourceLimits("256m", 1, 64), WARNINGS::add).open(sources, JavaRuntime.JAVA_21);
  }

  @AfterAll
  static void destroyIt() {
    if (session != null) {
      session.close();
      assertThat(WARNINGS).isEmpty();
    }
  }

  @Test
  void seesACopyOfTheSourcesAndCanWriteThere() {
    StepResult result = shell(NetworkAccess.NONE, "cat hello.txt && touch built && id -u");

    assertThat(result.succeeded()).isTrue();
    assertThat(result.output()).contains("bonjour", "1000");
    assertThat(sources.resolve("built")).doesNotExist();
  }

  @Test
  void hasNoPrivilegeAndCannotChangeTheSystem() {
    StepResult result = shell(NetworkAccess.NONE, "grep -E 'CapEff|NoNewPrivs' /proc/self/status; touch /etc/x");

    assertThat(result.exitCode()).isNotZero();
    assertThat(result.output()).contains("0000000000000000", "NoNewPrivs:\t1", "Read-only file system");
  }

  @Test
  void reachesNothingWithoutNetworkAccess() {
    StepResult result = shell(NetworkAccess.NONE, "ip -o link | grep -v ' lo:' | wc -l");

    assertThat(result.output()).startsWith("0");
  }

  @Test
  void reachesOnlyTheDependencyRepositoriesThroughTheProxy() {
    StepResult result = shell(NetworkAccess.DEPENDENCIES_ONLY, """
        ask() { (printf 'CONNECT %s HTTP/1.1\\r\\nHost: %s\\r\\n\\r\\n' "$1" "$1"; sleep 3) \
          | nc gqs-proxy 3128 | head -1; }
        ask repo.maven.apache.org:443
        ask example.com:443
        ask host.docker.internal:443
        wget -q -T 5 -O - --proxy off https://repo.maven.apache.org/maven2/ 2>&1 || echo no-direct-access
        """);

    assertThat(result.output().lines()).satisfiesExactly(
        line -> assertThat(line).contains("200"),
        line -> assertThat(line).contains("403"),
        line -> assertThat(line).contains("403"),
        line -> assertThat(line).contains("bad address"),
        line -> assertThat(line).isEqualTo("no-direct-access"));
  }

  @Test
  void isStoppedWhenItLastsTooLong() {
    StepResult result = session.run(
        new BuildStep(List.of("sleep", "60"), NetworkAccess.NONE, Duration.ofSeconds(3)));

    assertThat(result.timedOut()).isTrue();
    assertThat(shell(NetworkAccess.NONE, "true").succeeded()).isTrue();
  }

  /** Le code 125 sert à Docker pour ses propres échecs : donné par l'étape, il reste un résultat (D81). */
  @Test
  void givesBackTheCodeOfAStepThatImitatesADockerFailure() {
    assertThat(shell(NetworkAccess.NONE, "exit 125").exitCode()).isEqualTo(125);
    assertThat(shell(NetworkAccess.NONE, "true").succeeded()).isTrue();
  }

  private static StepResult shell(NetworkAccess network, String script) {
    return session.run(new BuildStep(List.of("sh", "-c", script), network, Duration.ofMinutes(1)));
  }
}
