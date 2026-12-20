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
 * Il récupère le code, fige le commit et comprend de quel projet il s'agit ; les contrôles viendront ensuite.
 */
public final class AnalyseRepository {

  private final SourceRepository source;
  private final ProjectDetector detector;

  public AnalyseRepository(SourceRepository source, ProjectDetector detector) {
    this.source = source;
    this.detector = detector;
  }

  /**
   * @throws ProjectDetectionException le projet n'est pas pris en charge ou sa configuration est refusée
   */
  public FetchedProject analyse(RepositoryUrl url, GitRef ref, Path directory) {
    ClonedRepository repository = source.fetch(url, ref, directory);
    return new FetchedProject(repository, detector.detect(repository.directory()));
  }
}
