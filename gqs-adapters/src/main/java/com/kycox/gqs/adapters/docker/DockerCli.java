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
import java.util.List;
import java.util.Map;

/** La commande {@code docker}. */
@FunctionalInterface
public interface DockerCli {

  /**
   * Lance {@code docker} avec ces arguments, et l'arrête au bout de la durée maximale.
   *
   * @param environment variables ajoutées à l'environnement de la commande {@code docker} : c'est ainsi qu'un secret
   *     passe à un conteneur par {@code --env NOM} (sans valeur), sans jamais figurer dans les arguments
   */
  StepResult run(List<String> arguments, Map<String, String> environment, Duration timeout);

  default StepResult run(List<String> arguments, Duration timeout) {
    return run(arguments, Map.of(), timeout);
  }
}
