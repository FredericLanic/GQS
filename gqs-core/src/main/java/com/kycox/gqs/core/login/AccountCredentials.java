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

import java.util.OptionalLong;

/** Le mot de passe d'un compte, changé par son titulaire. */
public interface AccountCredentials {

  /**
   * Enregistre la nouvelle empreinte et ferme les sessions ouvertes. Rend la nouvelle version des sessions, pour garder
   * celle qui a fait le changement ; vide si le compte est désactivé, n'existe plus ou n'en est plus à
   * {@code expectedVersion} : un changement en cours n'écrase pas un autre. Lève une
   * {@link com.kycox.gqs.core.AccountException} si les comptes sont inaccessibles.
   */
  OptionalLong changePassword(long accountId, long expectedVersion, String passwordHash);
}
