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

import com.kycox.gqs.core.StepResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/** Crée un volume, un réseau et un conteneur, puis attend d'être tué : un GQS arrêté brutalement. */
final class DockerObjectsCreator {

  private DockerObjectsCreator() {
  }

  /** @param args le nom des objets, puis le fichier à écrire quand tout est créé */
  public static void main(String[] args) throws Exception {
    DockerCli docker = LabellingDockerCli.ofThisProgram();
    String name = args[0];
    create(docker, "volume", "create", name);
    create(docker, "network", "create", "--internal", name);
    create(docker, "run", "--detach", "--name", name, "--network", name, "--volume", name + ":/work", "alpine:3",
        "sleep", "300");
    Files.createFile(Path.of(args[1]));
    Thread.sleep(120_000);
  }

  private static void create(DockerCli docker, String... arguments) {
    StepResult result = docker.run(List.of(arguments), Duration.ofMinutes(2));
    if (!result.succeeded()) {
      throw new IllegalStateException(result.output());
    }
  }
}
