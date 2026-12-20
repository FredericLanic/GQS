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

import java.util.Deque;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Un nettoyage fait une seule fois : à la fermeture, ou à l'arrêt du programme (Ctrl+C).
 * À l'arrêt, les nettoyages en attente se font l'un après l'autre, le dernier ouvert en premier : le bac à sable
 * est détruit avant que le dossier qu'il copie ne soit supprimé.
 */
final class Cleanup implements AutoCloseable {

  private static final Deque<Cleanup> PENDING = new ConcurrentLinkedDeque<>();

  static {
    Runtime.getRuntime().addShutdownHook(new Thread(Cleanup::runPending));
  }

  private final Runnable task;
  private boolean done;

  private Cleanup(Runnable task) {
    this.task = task;
  }

  static Cleanup onExit(Runnable task) {
    Cleanup cleanup = new Cleanup(task);
    PENDING.addLast(cleanup);
    return cleanup;
  }

  /** Ce que lance l'arrêt du programme. */
  static void runPending() {
    for (Cleanup cleanup = PENDING.pollLast(); cleanup != null; cleanup = PENDING.pollLast()) {
      cleanup.runOnce();
    }
  }

  /** Un second appelant attend la fin du premier : l'ordre des nettoyages est ainsi gardé. */
  private synchronized void runOnce() {
    if (!done) {
      done = true;
      task.run();
    }
  }

  @Override
  public void close() {
    runOnce();
    PENDING.remove(this);
  }
}
