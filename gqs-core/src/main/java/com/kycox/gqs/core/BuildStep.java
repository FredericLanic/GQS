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
package com.kycox.gqs.core;

import java.time.Duration;
import java.util.List;

/**
 * Une commande à lancer dans le bac à sable. Chaque argument est séparé : aucun n'est lu par un shell.
 */
public record BuildStep(List<String> command, NetworkAccess network, Duration timeout) {

  public BuildStep {
    command = List.copyOf(command);
    if (command.isEmpty()) {
      throw new IllegalArgumentException("Commande vide.");
    }
    if (!timeout.isPositive()) {
      throw new IllegalArgumentException("Durée maximale invalide : " + timeout);
    }
  }
}
