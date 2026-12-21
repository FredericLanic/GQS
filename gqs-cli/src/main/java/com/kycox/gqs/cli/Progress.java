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

import java.io.PrintWriter;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Les traces d'avancement : une ligne au début d'un travail long, un signe de vie régulier tant qu'il dure, puis sa
 * durée. Tout part sur la sortie d'erreur, pour que le rapport sur la sortie standard reste net.
 */
final class Progress {

  /** Un signe de vie toutes les 30 secondes : assez rare pour ne pas noyer le terminal. */
  static final Duration HEARTBEAT = Duration.ofSeconds(30);

  private final Supplier<PrintWriter> err;
  private final Duration heartbeat;

  /** @param err lu à chaque trace : la sortie d'erreur n'existe qu'une fois la commande assemblée */
  Progress(Supplier<PrintWriter> err, Duration heartbeat) {
    this.err = err;
    this.heartbeat = heartbeat;
  }

  /** Une information brève, sans durée. */
  void say(String message) {
    err.get().println(message);
  }

  /** Lance le travail en le racontant ; une exception le traverse sans trace de fin. */
  <T> T during(String label, Supplier<T> work) {
    say(label + " ...");
    long start = System.nanoTime();
    ScheduledExecutorService ticker = Executors.newSingleThreadScheduledExecutor(task -> {
      Thread thread = new Thread(task, "gqs-progress");
      thread.setDaemon(true);
      return thread;
    });
    ticker.scheduleAtFixedRate(() -> say("  ... toujours en cours (" + since(start) + ")"),
        heartbeat.toMillis(), heartbeat.toMillis(), TimeUnit.MILLISECONDS);
    try {
      T result = work.get();
      say("  terminé en " + since(start));
      return result;
    } finally {
      ticker.shutdownNow();
    }
  }

  static String format(Duration duration) {
    long seconds = duration.toSeconds();
    return seconds < 60 ? seconds + " s" : "%d min %02d s".formatted(seconds / 60, seconds % 60);
  }

  private static String since(long startNanos) {
    return format(Duration.ofNanos(System.nanoTime() - startNanos));
  }
}
