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
package com.kycox.gqs.web;

import com.kycox.gqs.core.AnalysisStep;
import com.kycox.gqs.core.StepProgress;
import java.time.Duration;
import java.time.Instant;

/** Une étape d'une analyse en cours, prête à afficher. */
record StepView(String name, String progress) {

  /** @param now l'heure de la lecture, pour l'étape qui dure encore */
  static StepView of(StepProgress step, Instant now) {
    String progress = step.finishedAt()
        .map(end -> "a duré " + format(step.startedAt(), end))
        .orElseGet(() -> "en cours depuis " + format(step.startedAt(), now));
    return new StepView(name(step.step()), progress);
  }

  private static String name(AnalysisStep step) {
    return switch (step) {
      case CLONE -> "Clone du dépôt";
      case DEPENDENCIES -> "Bac à sable : dépendances et compilation";
      case BUILD -> "Bac à sable : build et tests";
      case SONAR -> "Analyse Sonar";
      case SECRETS -> "Contrôle des secrets";
      case LIBRARIES -> "Contrôle des bibliothèques";
      case CODE_SECURITY -> "Contrôle de sécurité du code";
    };
  }

  /** Jamais négative : l'heure du poste a pu être changée pendant l'étape. */
  private static String format(Instant start, Instant end) {
    long seconds = Math.max(0, Duration.between(start, end).toSeconds());
    return seconds < 60 ? seconds + " s" : "%d min %02d s".formatted(seconds / 60, seconds % 60);
  }
}
