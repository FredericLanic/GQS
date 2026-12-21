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

import com.kycox.gqs.core.JavaRuntime;
import com.kycox.gqs.adapters.docker.DockerCli;
import com.kycox.gqs.adapters.docker.ProcessDockerCli;
import com.kycox.gqs.core.Sandbox;
import com.kycox.gqs.core.SandboxSession;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Bac à sable Docker : un volume, un réseau fermé et son proxy par analyse, et un conteneur jetable par étape.
 * Rien du poste n'est monté dans les conteneurs.
 */
public final class DockerSandbox implements Sandbox {

  private final DockerCli docker;
  private final Function<JavaRuntime, String> images;
  private final ResourceLimits limits;
  private final Consumer<String> warnings;

  /**
   * @param imageName nom des images des étapes, avec les outils de build : l'étiquette est le numéro de Java
   *     (par exemple {@code gqs-maven:21})
   * @param warnings reçoit ce qui n'a pas pu être supprimé
   */
  public DockerSandbox(String imageName, ResourceLimits limits, Consumer<String> warnings) {
    this(new ProcessDockerCli(List.of("docker")), java -> imageName + ":" + java.version(), limits, warnings);
  }

  DockerSandbox(DockerCli docker, Function<JavaRuntime, String> images, ResourceLimits limits,
      Consumer<String> warnings) {
    this.docker = docker;
    this.images = images;
    this.limits = limits;
    this.warnings = warnings;
  }

  @Override
  public SandboxSession open(Path sources, JavaRuntime java) {
    String name = "gqs-" + UUID.randomUUID().toString().substring(0, 8);
    return new DockerSandboxSession(docker, name, sources, images.apply(java), limits, warnings);
  }
}
