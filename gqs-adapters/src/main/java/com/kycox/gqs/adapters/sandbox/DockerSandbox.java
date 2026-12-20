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

import com.kycox.gqs.core.Sandbox;
import com.kycox.gqs.core.SandboxSession;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Bac à sable Docker : un volume, un réseau fermé et son proxy par analyse, et un conteneur jetable par étape.
 * Rien du poste n'est monté dans les conteneurs.
 */
public final class DockerSandbox implements Sandbox {

  private final DockerCli docker;
  private final String image;
  private final ResourceLimits limits;
  private final Consumer<String> warnings;

  /**
   * @param image image des étapes, avec les outils de build
   * @param warnings reçoit ce qui n'a pas pu être supprimé
   */
  public DockerSandbox(String image, ResourceLimits limits, Consumer<String> warnings) {
    this(new ProcessDockerCli(List.of("docker")), image, limits, warnings);
  }

  DockerSandbox(DockerCli docker, String image, ResourceLimits limits, Consumer<String> warnings) {
    this.docker = docker;
    this.image = image;
    this.limits = limits;
    this.warnings = warnings;
  }

  @Override
  public SandboxSession open(Path sources) {
    String name = "gqs-" + UUID.randomUUID().toString().substring(0, 8);
    DockerSandboxSession session = new DockerSandboxSession(docker, name, image, limits, warnings);
    try {
      session.prepare(sources);
    } catch (RuntimeException e) {
      session.close();
      throw e;
    }
    return session;
  }
}
