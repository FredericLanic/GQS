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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Les mesures de Sonar sur tout le code.
 *
 * @param coverage couverture en pourcentage ; absente si aucun rapport de couverture n'a été lu
 *     (ce n'est pas 0 %, et la barrière ne la voit pas)
 * @param duplication lignes dupliquées, en pourcentage
 * @param hotspotsToReview points sensibles restant à revoir (avertissements, D3)
 * @param linesByLanguage lignes de code par langage (clé de Sonar : {@code java}, {@code ts}, …), les plus
 *     nombreuses d'abord : ce que Sonar a réellement jugé
 * @param coverageByLanguage comptes de couverture par langage (mêmes clés), sommés fichier par fichier ; un langage
 *     sans rapport de couverture n'y figure pas
 */
public record QualityMeasures(Optional<Double> coverage, double duplication, int linesOfCode, int bugs,
    int vulnerabilities, int hotspotsToReview, Rating reliability, Rating security, Rating maintainability,
    Map<String, Integer> linesByLanguage, Map<String, CoverageCounts> coverageByLanguage) {

  public QualityMeasures {
    linesByLanguage = Collections.unmodifiableMap(new LinkedHashMap<>(linesByLanguage));
    coverageByLanguage = Collections.unmodifiableMap(new LinkedHashMap<>(coverageByLanguage));
    if (coverage.isPresent() && !inPercent(coverage.get())) {
      throw new IllegalArgumentException("Couverture hors de 0 à 100 : " + coverage.get());
    }
    if (!inPercent(duplication)) {
      throw new IllegalArgumentException("Duplication hors de 0 à 100 : " + duplication);
    }
    if (linesOfCode < 0 || bugs < 0 || vulnerabilities < 0 || hotspotsToReview < 0) {
      throw new IllegalArgumentException("Une mesure est négative.");
    }
  }

  /** Des mesures sans la couverture par langage. */
  public QualityMeasures(Optional<Double> coverage, double duplication, int linesOfCode, int bugs,
      int vulnerabilities, int hotspotsToReview, Rating reliability, Rating security, Rating maintainability,
      Map<String, Integer> linesByLanguage) {
    this(coverage, duplication, linesOfCode, bugs, vulnerabilities, hotspotsToReview, reliability, security,
        maintainability, linesByLanguage, Map.of());
  }

  /** Des mesures sans le détail par langage. */
  public QualityMeasures(Optional<Double> coverage, double duplication, int linesOfCode, int bugs,
      int vulnerabilities, int hotspotsToReview, Rating reliability, Rating security, Rating maintainability) {
    this(coverage, duplication, linesOfCode, bugs, vulnerabilities, hotspotsToReview, reliability, security,
        maintainability, Map.of());
  }

  /** La couverture sans {@link Optional} : vide si aucun rapport n'a été lu. */
  public OptionalDouble coverageValue() {
    return coverage.map(OptionalDouble::of).orElseGet(OptionalDouble::empty);
  }

  private static boolean inPercent(double value) {
    return value >= 0 && value <= 100;
  }
}
