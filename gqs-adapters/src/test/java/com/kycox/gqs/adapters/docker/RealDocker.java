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

import com.kycox.gqs.core.SandboxException;
import com.kycox.gqs.core.StepResult;
import java.time.Duration;
import java.util.List;

/** Le Docker du poste, pour les tests qui en ont besoin. */
public final class RealDocker {

  private static final DockerCli CLI = new ProcessDockerCli(List.of("docker"));

  private RealDocker() {
  }

  public static boolean runsLinuxContainers() {
    try {
      StepResult info = run(Duration.ofSeconds(30), "info", "--format", "{{.OSType}}");
      return info.succeeded() && info.output().contains("linux");
    } catch (SandboxException e) {
      return false;
    }
  }

  public static StepResult run(Duration timeout, String... arguments) {
    return CLI.run(List.of(arguments), timeout);
  }
}
