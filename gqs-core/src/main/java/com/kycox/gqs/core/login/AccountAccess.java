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

/** Dit si un compte a toujours le droit d'être connecté. */
public interface AccountAccess {

  /**
   * La version des sessions du compte ; vide s'il est désactivé ou n'existe plus. Une session ouverte avec une autre
   * version ne vaut plus rien. Lève une {@link com.kycox.gqs.core.AccountException} si les comptes sont inaccessibles.
   */
  OptionalLong sessionVersion(long accountId);
}
