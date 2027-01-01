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

import java.util.List;

/**
 * Désactiver et réactiver des comptes : l'affaire d'un administrateur, ce que l'appelant vérifie. Toutes les méthodes
 * lèvent une {@link com.kycox.gqs.core.AccountException} si les comptes sont inaccessibles.
 */
public interface AccountAdministration {

  /** Ce qu'a donné une désactivation ou une réactivation. */
  enum Outcome {
    /** Le compte est dans l'état demandé, qu'il y soit déjà ou non. */
    DONE,
    UNKNOWN,
    /** Refusé : il ne resterait aucun administrateur actif. */
    LAST_ADMINISTRATOR
  }

  /** Tous les comptes, dans l'ordre de leurs noms. */
  List<ListedAccount> list();

  /** Ferme aussi les sessions ouvertes du compte. */
  Outcome disable(long accountId);

  Outcome enable(long accountId);
}
