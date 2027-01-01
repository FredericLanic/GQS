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

import java.time.Instant;

/**
 * Les essais de connexion comptés sous un même nom.
 *
 * @param count        le nombre d'essais depuis la dernière remise à zéro
 * @param last         le dernier essai compté
 * @param blockedUntil avant cet instant, aucun essai n'est admis
 */
public record Attempts(int count, Instant last, Instant blockedUntil) {

  /** Aucun essai compté. */
  static final Attempts NONE = new Attempts(0, Instant.EPOCH, Instant.EPOCH);

  boolean blockedAt(Instant now) {
    return now.isBefore(blockedUntil);
  }
}
