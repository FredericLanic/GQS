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

import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.ProjectQueue;
import java.time.Duration;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import picocli.CommandLine;

/**
 * Le worker, {@code gqs process --watch} : un passage sur la file dès qu'une demande attend, jusqu'à un Ctrl+C. Après une
 * panne, il attend puis recommence. Le verrou d'analyse n'est pris que pendant un passage : un worker inactif n'empêche pas
 * {@code gqs analyse} (D62).
 */
final class QueueWatch {

  static final String IDLE = "La file d'attente est vide : le worker attend des demandes (Ctrl+C pour l'arrêter).";
  static final String BUSY = "Une autre analyse GQS est en cours sur ce poste : le worker attend son tour.";

  /** Un passage sur la file ; rend faux si l'utilisateur a interrompu. */
  interface Pass {
    boolean run(CommandLine console, BooleanSupplier stopped, Consumer<String> results) throws Exception;
  }

  private final CodeAnalyser analyser;
  private final ProjectQueue queue;
  private final AnalysisLock lock;
  private final Pass pass;
  private final Function<Runnable, Interruption> interruptions;
  private final WatchPauses pauses;

  QueueWatch(CodeAnalyser analyser, ProjectQueue queue, AnalysisLock lock, Pass pass,
      Function<Runnable, Interruption> interruptions, WatchPauses pauses) {
    this.analyser = analyser;
    this.queue = queue;
    this.lock = lock;
    this.pass = pass;
    this.interruptions = interruptions;
    this.pauses = pauses;
  }

  /**
   * Ne finit que par un Ctrl+C ou une erreur imprévue. Sonar est vérifié au lancement, quand l'utilisateur est là pour
   * lire le message : un jeton absent n'est pas une panne qui passe.
   */
  int run(CommandLine console) throws Exception {
    analyser.checkReady();
    try (Interruption stop = interruptions.apply(() -> console.getErr().println("Arrêt du worker."))) {
      Rounds rounds = new Rounds(console, stop);
      Optional<Duration> pause = rounds.next();
      while (pause.isPresent() && !stop.happensWithin(pause.get())) {
        pause = rounds.next();
      }
      return CommandLine.ExitCode.SOFTWARE;
    }
  }

  /** Les tours d'un worker lancé, et ce qu'il en retient : ce qu'il vient de dire et ses pannes de suite. */
  private final class Rounds {

    private final CommandLine console;
    private final Interruption stop;
    private String said = "";
    private int outages;

    private Rounds(CommandLine console, Interruption stop) {
      this.console = console;
      this.stop = stop;
    }

    /** @return l'attente avant le tour suivant, vide s'il faut s'arrêter */
    private Optional<Duration> next() throws Exception {
      try {
        if (!queue.hasWaiting()) {
          outages = 0;
          return idle(IDLE);
        }
        Optional<Boolean> finished = lock.ifFree(() -> pass.run(console, stop::requested, this::succeed));
        if (finished.isEmpty()) {
          return idle(BUSY);
        }
        return finished.get() ? Optional.of(Duration.ZERO) : Optional.empty();
      } catch (RuntimeException outage) {
        // D'abord : ce qui échoue pendant un Ctrl+C n'est ni une panne, ni un défaut de GQS.
        if (stop.happened()) {
          return Optional.empty();
        }
        if (!ExpectedFailures.include(outage)) {
          throw outage;
        }
        return Optional.of(afterOutage(outage));
      }
    }

    private void succeed(String result) {
      outages = 0;
      said = "";
      console.getOut().println("Résultat enregistré : " + result);
    }

    /** Dit une seule fois pourquoi il attend, pas à chaque regard. */
    private Optional<Duration> idle(String reason) {
      if (!reason.equals(said)) {
        console.getOut().println(reason);
        said = reason;
      }
      return Optional.of(pauses.idle());
    }

    private Duration afterOutage(RuntimeException outage) {
      Duration pause = pauses.afterOutage(outages);
      outages++;
      said = "";
      ExpectedFailures.print(outage, console.getErr());
      console.getErr().println("Panne : nouvel essai dans " + Progress.format(pause) + ".");
      return pause;
    }
  }
}
