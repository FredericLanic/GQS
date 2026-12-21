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

import com.kycox.gqs.core.BuildOutputs;

/**
 * Le volume Docker du build : les sources copiées, ce que le build a écrit et ses bibliothèques.
 * Un adaptateur de confiance peut le monter en lecture seule ; il disparaît avec le bac à sable.
 *
 * @param volume nom du volume
 */
public record DockerBuildOutputs(String volume) implements BuildOutputs {
}
