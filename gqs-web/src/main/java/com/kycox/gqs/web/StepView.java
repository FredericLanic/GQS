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
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Une étape d'une analyse, prête à afficher. */
record StepView(String name, String progress) {

  /**
   * Les étapes d'une analyse en cours, dans l'ordre où elles ont commencé.
   *
   * @param now l'heure de la lecture, pour l'étape qui dure encore
   */
  static List<StepView> describeRunning(List<StepProgress> steps, Instant now) {
    return describe(steps, step -> "en cours depuis " + format(step.startedAt(), now));
  }

  /** Les étapes d'une analyse qui a son résultat : la fin d'une étape a pu ne pas être notée, et elle ne dure plus. */
  static List<StepView> describeAfterTheResult(List<StepProgress> steps) {
    return describe(steps, step -> "durée inconnue");
  }

  /**
   * La recette Maven ne retélécharge qu'après un build auquel il manquait une dépendance : la place d'une étape dans la
   * liste le dit. Une étape que la file n'a pas pu noter fausse ce libellé, sans effet sur le verdict.
   *
   * @param unfinished ce qu'on dit d'une étape restée sans fin
   */
  private static List<StepView> describe(List<StepProgress> steps, Function<StepProgress, String> unfinished) {
    List<StepView> views = new ArrayList<>();
    int attempts = 0;
    for (int index = 0; index < steps.size(); index++) {
      StepProgress step = steps.get(index);
      if (step.step() == AnalysisStep.BUILD) {
        attempts++;
      }
      BuildPlace place = new BuildPlace(attempts, isFetch(steps, index + 1));
      views.add(new StepView(name(step.step(), place), progress(step, unfinished)));
    }
    return List.copyOf(views);
  }

  private static boolean isFetch(List<StepProgress> steps, int index) {
    return index < steps.size() && steps.get(index).step() == AnalysisStep.DEPENDENCIES;
  }

  /**
   * Où en sont les builds à une étape donnée.
   *
   * @param attempts les builds commencés, cette étape comprise
   * @param fetchFollows un téléchargement suit cette étape
   */
  private record BuildPlace(int attempts, boolean fetchFollows) {
  }

  private static String progress(StepProgress step, Function<StepProgress, String> unfinished) {
    return step.finishedAt()
        .map(end -> "a duré " + format(step.startedAt(), end))
        .orElseGet(() -> unfinished.apply(step));
  }

  private static String name(AnalysisStep step, BuildPlace place) {
    return switch (step) {
      case CLONE -> "Clone du dépôt";
      case DEPENDENCIES -> place.attempts() == 0
          ? "Bac à sable : dépendances et compilation"
          : "Bac à sable : téléchargement d'une dépendance manquante";
      case BUILD -> buildName(place);
      case SONAR -> "Analyse Sonar";
      case SECRETS -> "Contrôle des secrets";
      case LIBRARIES -> "Contrôle des bibliothèques";
      case CODE_SECURITY -> "Contrôle de sécurité du code";
    };
  }

  private static String buildName(BuildPlace place) {
    String name = "Bac à sable : build et tests";
    if (place.attempts() > 1) {
      name += " (" + place.attempts() + "e essai)";
    }
    return place.fetchFollows() ? name + " : dépendance manquante" : name;
  }

  /** Jamais négative : l'heure du poste a pu être changée pendant l'étape. */
  private static String format(Instant start, Instant end) {
    long seconds = Math.max(0, Duration.between(start, end).toSeconds());
    return seconds < 60 ? seconds + " s" : "%d min %02d s".formatted(seconds / 60, seconds % 60);
  }
}
