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

/** Ce que le worker annonce. */
public interface WatchListener {

  /** Appelé depuis le fil d'arrêt du programme. */
  void stopping();

  void queueEmpty();

  void analysisBusy();

  /** @param pause l'attente avant le nouvel essai */
  void outage(RuntimeException failure, Duration pause);
}
