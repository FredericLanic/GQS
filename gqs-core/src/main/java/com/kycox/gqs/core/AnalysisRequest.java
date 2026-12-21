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

/**
 * Ce qu'on donne à l'analyse.
 *
 * @param sources le clone figé : le code jugé, tel qu'il est dans le commit, et non la copie que le build a pu changer
 * @param outputs ce que le build a produit
 */
public record AnalysisRequest(RepositoryUrl repository, CommitSha commit, Path sources, BuildOutputs outputs) {
}
