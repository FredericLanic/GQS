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
package com.kycox.gqs.web;

import com.kycox.gqs.core.login.AccountAccess;
import java.io.Serializable;
import java.util.OptionalLong;

/** Le compte d'une session et la version de ses sessions quand le mot de passe a été accepté. */
record OpenAccount(long id, long sessionVersion) implements Serializable {

  /** Faux une fois le compte désactivé, même réactivé depuis. */
  boolean isStillOpen(AccountAccess access) {
    OptionalLong current = access.sessionVersion(id);
    return current.isPresent() && current.getAsLong() == sessionVersion;
  }
}
