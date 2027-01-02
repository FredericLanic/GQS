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
 * Le signal d'arrêt du worker, qui sait aussi l'attendre. {@link #happened} peut patienter un court instant avant de
 * répondre : ce qui a échoué peut précéder l'annonce de l'arrêt.
 */
public interface WorkerStop extends StopSignal {

  /** Sans attendre : l'arrêt est-il déjà connu ? */
  boolean requested();

  /** Attend au plus cette durée ; rend vrai dès que l'arrêt est demandé. */
  boolean happensWithin(Duration pause);
}
