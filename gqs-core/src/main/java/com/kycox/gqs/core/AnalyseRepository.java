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
 * Cas d'usage : analyser un dépôt. Il est appelé par la ligne de commande, et le sera par le web.
 * Pour l'instant, il récupère le code et fige le commit ; les contrôles viendront ensuite.
 */
public final class AnalyseRepository {

  private final SourceRepository source;

  public AnalyseRepository(SourceRepository source) {
    this.source = source;
  }

  public ClonedRepository analyse(RepositoryUrl url, GitRef ref, Path directory) {
    return source.fetch(url, ref, directory);
  }
}
