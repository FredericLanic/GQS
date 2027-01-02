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

import com.kycox.gqs.core.analysis.StopSignal;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Guette l'arrêt du programme (Ctrl+C) pendant une analyse, ou entre deux : ce qui échoue alors ne dit rien du code jugé.
 */
final class Interruption implements StopSignal {

  /** La commande docker peut s'arrêter un instant avant que Java ne signale l'arrêt. */
  private static final Duration GRACE = Duration.ofMillis(500);

  private final CountDownLatch raised = new CountDownLatch(1);
  private final Thread hook;

  private Interruption(Runnable notice) {
    this.hook = new Thread(() -> {
      raised.countDown();
      notice.run();
    });
  }

  /** @param notice ce qu'il faut dire à l'utilisateur quand il interrompt */
  static Interruption watch(Runnable notice) {
    Interruption interruption = new Interruption(notice);
    Runtime.getRuntime().addShutdownHook(interruption.hook);
    return interruption;
  }

  /** Ce que lance l'arrêt du programme. */
  Thread hook() {
    return hook;
  }

  @Override
  public boolean happened() {
    return happensWithin(GRACE);
  }

  /** Sans attendre : l'arrêt est-il déjà connu ? */
  boolean requested() {
    return raised.getCount() == 0;
  }

  /** Attend au plus cette durée ; rend vrai dès que le programme s'arrête. */
  boolean happensWithin(Duration pause) {
    try {
      return raised.await(pause.toMillis(), TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return true;
    }
  }

  @Override
  public void close() {
    try {
      Runtime.getRuntime().removeShutdownHook(hook);
    } catch (IllegalStateException e) {
      // Le programme s'arrête déjà.
    }
  }
}
