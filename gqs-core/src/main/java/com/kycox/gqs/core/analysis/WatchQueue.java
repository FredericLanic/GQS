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
package com.kycox.gqs.core.analysis;

import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.ProjectQueue;
import java.time.Duration;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Cas d'usage : le worker. Un passage sur la file dès qu'une demande attend, jusqu'à un Ctrl+C. Après une panne, il
 * attend puis recommence. Le verrou d'analyse n'est pris que pendant un passage : un worker inactif n'empêche pas une
 * autre analyse (D62).
 */
public final class WatchQueue {

  private final CodeAnalyser analyser;
  private final ProjectQueue queue;
  private final AnalysisSlot slot;
  private final Function<Runnable, ? extends WorkerStop> stopSignals;
  private final Predicate<RuntimeException> isOutage;
  private final WatchPauses pauses;

  /** @param isOutage distingue une panne, après laquelle réessayer, d'un défaut de GQS */
  public WatchQueue(CodeAnalyser analyser, ProjectQueue queue, AnalysisSlot slot,
      Function<Runnable, ? extends WorkerStop> stopSignals, Predicate<RuntimeException> isOutage, WatchPauses pauses) {
    this.analyser = analyser;
    this.queue = queue;
    this.slot = slot;
    this.stopSignals = stopSignals;
    this.isOutage = isOutage;
    this.pauses = pauses;
  }

  /**
   * Ne finit que par un Ctrl+C ou une erreur imprévue. Sonar est vérifié au lancement, quand l'utilisateur est là pour
   * lire le message : un jeton absent n'est pas une panne qui passe.
   */
  public void watch(QueuePass pass, WatchListener listener) throws Exception {
    analyser.checkReady();
    try (WorkerStop stop = stopSignals.apply(listener::stopping)) {
      Rounds rounds = new Rounds(pass, listener, stop);
      Optional<Duration> pause = rounds.next();
      while (pause.isPresent() && !stop.happensWithin(pause.get())) {
        pause = rounds.next();
      }
    }
  }

  /** Pourquoi le worker n'a rien à faire. */
  private enum Idle {
    EMPTY_QUEUE, BUSY_SLOT
  }

  /** Les tours d'un worker lancé, et ce qu'il en retient : ce qu'il vient de dire et ses pannes de suite. */
  private final class Rounds {

    private final QueuePass pass;
    private final WatchListener listener;
    private final WorkerStop stop;
    private Optional<Idle> said = Optional.empty();
    private int outages;

    private Rounds(QueuePass pass, WatchListener listener, WorkerStop stop) {
      this.pass = pass;
      this.listener = listener;
      this.stop = stop;
    }

    /** @return l'attente avant le tour suivant, vide s'il faut s'arrêter */
    private Optional<Duration> next() throws Exception {
      try {
        if (!queue.hasWaiting()) {
          outages = 0;
          return idle(Idle.EMPTY_QUEUE);
        }
        Optional<Boolean> finished = slot.ifFree(() -> pass.run(stop::requested, this::succeed));
        if (finished.isEmpty()) {
          return idle(Idle.BUSY_SLOT);
        }
        return finished.get() ? Optional.of(Duration.ZERO) : Optional.empty();
      } catch (RuntimeException outage) {
        // D'abord : ce qui échoue pendant un Ctrl+C n'est ni une panne, ni un défaut de GQS.
        if (stop.happened()) {
          return Optional.empty();
        }
        if (!isOutage.test(outage)) {
          throw outage;
        }
        return Optional.of(afterOutage(outage));
      }
    }

    private void succeed() {
      outages = 0;
      said = Optional.empty();
    }

    /** Dit une seule fois pourquoi il attend, pas à chaque regard. */
    private Optional<Duration> idle(Idle reason) {
      if (!said.equals(Optional.of(reason))) {
        tell(reason);
        said = Optional.of(reason);
      }
      return Optional.of(pauses.idle());
    }

    private void tell(Idle reason) {
      switch (reason) {
        case EMPTY_QUEUE -> listener.queueEmpty();
        case BUSY_SLOT -> listener.analysisBusy();
      }
    }

    private Duration afterOutage(RuntimeException outage) {
      Duration pause = pauses.afterOutage(outages);
      outages++;
      said = Optional.empty();
      listener.outage(outage, pause);
      return pause;
    }
  }
}
