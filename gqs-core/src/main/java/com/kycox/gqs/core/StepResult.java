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

/**
 * Le résultat d'une commande.
 *
 * @param exitCode code de sortie de la commande
 * @param timedOut la commande a été arrêtée, sa durée maximale étant dépassée
 * @param output fin de la sortie de la commande, de taille limitée
 */
public record StepResult(int exitCode, boolean timedOut, String output) {

  public boolean succeeded() {
    return !timedOut && exitCode == 0;
  }
}
