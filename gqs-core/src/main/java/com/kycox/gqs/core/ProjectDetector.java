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

import java.nio.file.Path;

/** Comprend de quel projet il s'agit, à partir de ses fichiers ; mis en œuvre par un adaptateur. */
@FunctionalInterface
public interface ProjectDetector {

  /**
   * Ne lance rien du projet : il ne fait que lire ses fichiers.
   *
   * @throws ProjectDetectionException le projet n'est pas pris en charge, ou sa configuration est refusée
   */
  ProjectDescription detect(Path sources);
}
