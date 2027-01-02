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

import com.kycox.gqs.core.analysis.WatchListener;
import com.kycox.gqs.core.analysis.WatchQueue;
import java.time.Duration;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import picocli.CommandLine;

/** Le worker lancé depuis le terminal, {@code gqs process --watch} : ce qu'il écrit. */
final class ConsoleQueueWatch {

  static final String IDLE = "La file d'attente est vide : le worker attend des demandes (Ctrl+C pour l'arrêter).";
  static final String BUSY = "Une autre analyse GQS est en cours sur ce poste : le worker attend son tour.";

  /** Un passage sur la file ; rend faux si l'utilisateur a interrompu. */
  interface Pass {
    boolean run(CommandLine console, BooleanSupplier stopped, Consumer<String> results) throws Exception;
  }

  private final WatchQueue watchQueue;
  private final Pass pass;

  ConsoleQueueWatch(WatchQueue watchQueue, Pass pass) {
    this.watchQueue = watchQueue;
    this.pass = pass;
  }

  /** Le worker ne finit que par un Ctrl+C ou une erreur : son code de sortie le dit. */
  int run(CommandLine console) throws Exception {
    watchQueue.watch((stopped, resultRecorded) -> pass.run(console, stopped, result -> {
      resultRecorded.run();
      console.getOut().println("Résultat enregistré : " + result);
    }), new Listener(console));
    return CommandLine.ExitCode.SOFTWARE;
  }

  private record Listener(CommandLine console) implements WatchListener {

    @Override
    public void stopping() {
      console.getErr().println("Arrêt du worker.");
    }

    @Override
    public void queueEmpty() {
      console.getOut().println(IDLE);
    }

    @Override
    public void analysisBusy() {
      console.getOut().println(BUSY);
    }

    @Override
    public void outage(RuntimeException failure, Duration pause) {
      ExpectedFailures.print(failure, console.getErr());
      console.getErr().println("Panne : nouvel essai dans " + Progress.format(pause) + ".");
    }
  }
}
