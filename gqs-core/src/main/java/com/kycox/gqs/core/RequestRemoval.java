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
package com.kycox.gqs.core;

/** Retire de la file une demande en attente (D55). */
public interface RequestRemoval {

  /** Ce qu'il est advenu de la demande. */
  enum Outcome {
    REMOVED,
    /** En cours d'analyse ou terminée : elle reste dans la file. */
    NOT_WAITING,
    UNKNOWN
  }

  /**
   * Supprime la demande de ce numéro si elle attend, même abîmée. La demande qu'un demandeur n'a pas le droit de voir
   * est {@link Outcome#UNKNOWN}. Lève une {@link QueueException} si la file ne peut pas
   * être lue ou écrite.
   */
  Outcome remove(long id, Requester requester);
}
