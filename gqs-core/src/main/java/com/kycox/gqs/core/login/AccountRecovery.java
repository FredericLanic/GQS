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

import com.kycox.gqs.core.Username;

/** Le dépannage d'un compte, depuis ce poste. */
public interface AccountRecovery {

  /**
   * Enregistre la nouvelle empreinte, retire le second facteur et ses codes de secours, et ferme les sessions, d'un seul
   * tenant. Faux si ce nom n'existe pas. Lève une {@link com.kycox.gqs.core.AccountException} si les comptes sont
   * inaccessibles.
   */
  boolean reset(Username username, String passwordHash);
}
