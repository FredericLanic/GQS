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

import java.time.Duration;

/**
 * Les attentes du worker. Après une panne, l'attente double à chaque nouvelle panne : une demande qui en provoque
 * toujours est réessayée au plus {@code ProjectQueue.MAXIMUM_ATTEMPTS} fois (D81), mais pas en boucle serrée.
 *
 * @param idle    entre deux regards sur une file vide, ou sur un verrou pris
 * @param outage  après une première panne
 * @param longest l'attente la plus longue après une panne
 */
public record WatchPauses(Duration idle, Duration outage, Duration longest) {

  public static final WatchPauses DEFAULTS =
      new WatchPauses(Duration.ofSeconds(10), Duration.ofMinutes(1), Duration.ofMinutes(15));

  /** @param previous le nombre de pannes de suite avant celle-ci */
  Duration afterOutage(int previous) {
    Duration pause = outage;
    for (int doubled = 0; doubled < previous && pause.compareTo(longest) < 0; doubled++) {
      pause = pause.multipliedBy(2);
    }
    return pause.compareTo(longest) < 0 ? pause : longest;
  }
}
