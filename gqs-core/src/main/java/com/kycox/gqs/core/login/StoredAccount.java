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

import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.Username;

/** Un compte tel qu'il est enregistré. */
public record StoredAccount(long id, Username username, String passwordHash, AccountRole role,
    boolean disabled, long sessionVersion) {

  AccountIdentity identity() {
    return new AccountIdentity(id, username, role, sessionVersion);
  }

  /** L'empreinte du mot de passe ne va dans aucun journal. */
  @Override
  public String toString() {
    return "StoredAccount[id=" + id + ", username=" + username + ", role=" + role + ", disabled=" + disabled + "]";
  }
}
