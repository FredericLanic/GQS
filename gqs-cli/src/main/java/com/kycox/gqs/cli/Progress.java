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
package com.kycox.gqs.cli;

import com.kycox.gqs.core.AnalysisStep;
import com.kycox.gqs.core.analysis.StepTracker;
import java.io.PrintWriter;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Les traces d'avancement : une ligne au début d'un travail long, un signe de vie régulier tant qu'il dure, puis sa
 * durée. Tout part sur la sortie d'erreur, pour que le rapport sur la sortie standard reste net. Chaque étape est aussi
 * notée dans la file, si l'analyse vient d'une demande.
 */
final class Progress implements StepTracker {

  /** Un signe de vie toutes les 30 secondes : assez rare pour ne pas noyer le terminal. */
  static final Duration HEARTBEAT = Duration.ofSeconds(30);

  private final Supplier<PrintWriter> err;
  private final Duration interval;
  private final StepNotes notes;

  /** @param err lu à chaque trace : la sortie d'erreur n'existe qu'une fois la commande assemblée */
  Progress(Supplier<PrintWriter> err, Duration interval, StepNotes notes) {
    this.err = err;
    this.interval = interval;
    this.notes = notes;
  }

  /** Une information brève, sans durée. */
  void say(String message) {
    err.get().println(message);
  }

  @Override
  public <T> T during(AnalysisStep step, Supplier<T> work) {
    return during(step, label(step), work);
  }

  /**
   * Ce que le terminal dit d'une étape. Pour {@code DEPENDENCIES} et {@code BUILD}, c'est la suite de « Étape n du bac à
   * sable : », que {@link ProgressSandbox} écrit devant.
   */
  static String label(AnalysisStep step) {
    return switch (step) {
      case CLONE -> "Clone : téléchargement du dépôt et détection du projet";
      case DEPENDENCIES -> "téléchargement des dépendances (seuls les dépôts de dépendances sont joignables)";
      case BUILD -> "build et tests, sans réseau";
      case SONAR -> "Sonar : analyse dans un conteneur de confiance (copie des sources, scanner, calcul du rapport)";
      case SECRETS -> "Gitleaks : recherche de secrets dans un conteneur de confiance";
      case LIBRARIES -> "Trivy : recherche de bibliothèques vulnérables dans un conteneur de confiance";
      case CODE_SECURITY -> "SpotBugs : recherche de problèmes de sécurité dans un conteneur de confiance";
    };
  }

  /** Lance le travail d'une étape en le racontant. Dans la file, l'étape finit même si une exception la traverse. */
  <T> T during(AnalysisStep step, String label, Supplier<T> work) {
    notes.start(step);
    try {
      return telling(label, work);
    } finally {
      notes.finish();
    }
  }

  /** Une exception traverse le travail sans trace de fin. */
  private <T> T telling(String label, Supplier<T> work) {
    say(label + " ...");
    long start = System.nanoTime();
    T result;
    // Fermé à la sortie : plus aucun signe de vie ne peut paraître après la ligne « terminé ».
    try (ScheduledExecutorService ticker = newTicker()) {
      ticker.scheduleAtFixedRate(() -> say("  ... toujours en cours (" + since(start) + ")"),
          interval.toMillis(), interval.toMillis(), TimeUnit.MILLISECONDS);
      result = work.get();
    }
    say("  terminé en " + since(start));
    return result;
  }

  /** Un seul fil, en arrière-plan : il ne retient jamais la fin du programme. */
  private static ScheduledExecutorService newTicker() {
    return Executors.newSingleThreadScheduledExecutor(task -> {
      Thread thread = new Thread(task, "gqs-progress");
      thread.setDaemon(true);
      return thread;
    });
  }

  static String format(Duration duration) {
    long seconds = duration.toSeconds();
    return seconds < 60 ? seconds + " s" : "%d min %02d s".formatted(seconds / 60, seconds % 60);
  }

  private static String since(long startNanos) {
    return format(Duration.ofNanos(System.nanoTime() - startNanos));
  }
}
