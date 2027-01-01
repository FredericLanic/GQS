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
package com.kycox.gqs.core.login;

import java.time.Duration;
import java.time.Instant;

/**
 * Après quelques essais libres, une attente qui double à chaque essai, jusqu'à un plafond : aucun compteur ne bloque pour
 * toujours.
 *
 * @param freeAttempts les essais sans attente
 * @param maximumDelay l'attente la plus longue
 * @param forgetAfter  sans essai pendant ce temps, le compte repart de zéro
 */
record AttemptPolicy(int freeAttempts, Duration maximumDelay, Duration forgetAfter) {

  private static final Duration FIRST_DELAY = Duration.ofSeconds(1);
  /** Borne le décalage de bits : 2^20 secondes dépassent tous les plafonds. */
  private static final int MAXIMUM_DOUBLINGS = 20;

  /** Le compteur après un essai à cet instant. Pendant une attente, l'essai est refusé et ne compte pas. */
  Attempts after(Attempts before, Instant now) {
    if (before.blockedAt(now)) {
      return before;
    }
    int count = now.isBefore(before.last().plus(forgetAfter)) ? before.count() + 1 : 1;
    return new Attempts(count, now, now.plus(delayAfter(count)));
  }

  private Duration delayAfter(int count) {
    if (count <= freeAttempts) {
      return Duration.ZERO;
    }
    Duration doubled = FIRST_DELAY.multipliedBy(1L << Math.min(count - freeAttempts - 1, MAXIMUM_DOUBLINGS));
    return doubled.compareTo(maximumDelay) < 0 ? doubled : maximumDelay;
  }
}
