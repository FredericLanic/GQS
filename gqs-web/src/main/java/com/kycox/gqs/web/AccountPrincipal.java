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

import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.Requester;
import java.io.Serializable;
import java.security.Principal;

/** Le compte connecté, tel que la session le garde. */
record AccountPrincipal(long id, String username, AccountRole role) implements Principal, Serializable {

  @Override
  public String getName() {
    return username;
  }

  /** Ce que ce compte peut voir et supprimer (D79). */
  Requester requester() {
    return role == AccountRole.ADMIN ? new Requester.Administrator(id) : new Requester.Member(id);
  }
}
