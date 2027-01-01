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

import java.time.Duration;

/**
 * Ce qu'un utilisateur du site peut ajouter à la file (D80). Une demande supprimée avant que le worker l'ait prise ne
 * compte plus ; prise au moins une fois, elle compte encore (D81).
 *
 * @param maximumWaiting les demandes en attente au plus, analyse en cours comprise
 * @param maximumPerDay  les demandes ajoutées sur {@link #PERIOD} au plus
 */
public record RequestQuota(int maximumWaiting, int maximumPerDay) {

  /** La durée, glissante, sur laquelle les ajouts sont comptés. */
  public static final Duration PERIOD = Duration.ofHours(24);

  public static final RequestQuota MEMBER = new RequestQuota(3, 10);

  /** La règle et quoi faire, en une phrase affichable : elle ne contient que ces nombres. */
  public String rule() {
    return "Quota atteint : " + maximumWaiting + " demandes en attente au plus (analyse en cours comprise), et "
        + maximumPerDay + " ajoutées sur " + PERIOD.toHours() + " heures. Attendez la fin d'une analyse ou réessayez plus "
        + "tard ; supprimer une demande qui attend libère seulement une place en attente.";
  }

  /** Lève une {@link QuotaExceededException} si une demande de plus dépasserait le quota. */
  public void ensureAllowsOneMore(long waiting, long addedInThePeriod) {
    if (waiting >= maximumWaiting || addedInThePeriod >= maximumPerDay) {
      throw new QuotaExceededException(this);
    }
  }
}
