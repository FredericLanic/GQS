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
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * La commande {@code docker} de GQS : elle écrit le nom de son créateur sur tout ce qu'elle crée. Fait à un seul
 * endroit, pour qu'aucun conteneur, réseau ou volume n'y échappe ; {@link DockerLeftovers} s'en sert après un arrêt
 * brutal.
 */
public final class LabellingDockerCli implements DockerCli {

  private final DockerCli docker;
  private final Supplier<Owner> owner;

  /** @param owner lu seulement à la création d'un objet : assembler GQS ne doit rien écrire sur le disque */
  LabellingDockerCli(DockerCli docker, Supplier<Owner> owner) {
    this.docker = docker;
    this.owner = owner;
  }

  /** Le Docker du poste, au nom de ce programme. */
  public static DockerCli ofThisProgram() {
    return new LabellingDockerCli(new ProcessDockerCli(List.of("docker")), Owner::current);
  }

  @Override
  public StepResult run(List<String> arguments, Map<String, String> environment, Duration timeout) {
    return docker.run(labelled(arguments), environment, timeout);
  }

  private List<String> labelled(List<String> arguments) {
    int options = creationOptions(arguments);
    if (options == 0) {
      return arguments;
    }
    List<String> labelled = new ArrayList<>(arguments);
    labelled.addAll(options, owner.get().labels());
    return labelled;
  }

  /** Où commencent les options d'une commande qui crée un objet ; 0 pour toute autre commande. */
  private static int creationOptions(List<String> arguments) {
    return switch (arguments.getFirst()) {
      case "run", "create" -> 1;
      case "volume", "network" -> arguments.get(1).equals("create") ? 2 : 0;
      default -> 0;
    };
  }
}
