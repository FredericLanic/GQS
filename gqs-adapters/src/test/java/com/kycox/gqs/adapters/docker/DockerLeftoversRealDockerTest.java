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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Le ménage après un programme vraiment tué, avec un vrai Docker. Sauté s'il n'y en a pas ; la CI en a un. */
class DockerLeftoversRealDockerTest {

  private static final Duration TIMEOUT = Duration.ofMinutes(2);

  @TempDir
  private Path folder;

  private final String name = "gqs-leftover-" + UUID.randomUUID().toString().substring(0, 8);
  private final String unlabelled = name + "-unlabelled";
  private final List<String> messages = new ArrayList<>();
  private Process creator;

  @BeforeEach
  void startsAProgramThatCreatesObjects() throws Exception {
    assumeTrue(RealDocker.runsLinuxContainers(), "Docker absent : ménage non essayé");
    assertThat(RealDocker.run(TIMEOUT, "volume", "create", unlabelled).succeeded()).isTrue();
    Path log = folder.resolve("creator.log");
    Path ready = folder.resolve("ready");
    creator = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
        "-Duser.home=" + folder, "-cp", System.getProperty("java.class.path"), DockerObjectsCreator.class.getName(),
        name, ready.toString()).redirectErrorStream(true).redirectOutput(log.toFile()).start();
    long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(2);
    while (Files.notExists(ready) && creator.isAlive() && System.nanoTime() < deadline) {
      creator.waitFor(100, TimeUnit.MILLISECONDS);
    }
    assertThat(ready).as(new String(Files.readAllBytes(log), Charset.defaultCharset())).exists();
  }

  @AfterEach
  void removesEverything() throws InterruptedException {
    if (creator != null) {
      creator.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
      RealDocker.run(TIMEOUT, "rm", "--force", name);
      RealDocker.run(TIMEOUT, "network", "rm", "--force", name);
      RealDocker.run(TIMEOUT, "volume", "rm", "--force", name, unlabelled);
    }
  }

  @Test
  void removesTheObjectsOfAProgramOnceItIsKilledAndNothingElse() throws InterruptedException {
    leftoversOf(folder).remove();
    assertThat(remaining()).as("le programme tourne encore").containsExactly("container", "network", "volume");

    creator.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
    leftoversOf(folder.resolve("other")).remove();
    assertThat(remaining()).as("objets d'un autre dossier de GQS").containsExactly("container", "network", "volume");
    assertThat(messages).isEmpty();

    leftoversOf(folder).remove();
    assertThat(remaining()).isEmpty();
    assertThat(exists("volume", unlabelled)).as("un volume sans étiquette, malgré son nom").isTrue();
    assertThat(messages).containsExactly("Docker : restes d'une analyse précédente supprimés"
        + " (conteneurs : 1, réseaux : 1, volumes : 1).");
  }

  private DockerLeftovers leftoversOf(Path userHome) {
    return new DockerLeftovers(new ProcessDockerCli(List.of("docker")), userHome.resolve(".gqs/home.id"),
        messages::add);
  }

  private List<String> remaining() {
    return List.of("container", "network", "volume").stream().filter(kind -> exists(kind, name)).toList();
  }

  private static boolean exists(String kind, String name) {
    return RealDocker.run(TIMEOUT, kind, "inspect", name).succeeded();
  }
}
