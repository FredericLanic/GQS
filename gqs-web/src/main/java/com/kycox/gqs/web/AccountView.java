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
import com.kycox.gqs.core.login.ListedAccount;

/** Un compte tel que la page l'affiche. */
record AccountView(long id, String username, String role, String createdAt, String state, String tone,
    String action, String button) {

  static AccountView of(ListedAccount account) {
    return new AccountView(account.id(), account.username().value(),
        account.role() == AccountRole.ADMIN ? "Administrateur" : "Utilisateur",
        RequestView.shown(account.createdAt()), state(account), account.disabled() ? Tone.BAD.cssClass() : "",
        account.disabled() ? "enable" : "disable", account.disabled() ? "Réactiver" : "Désactiver");
  }

  private static String state(ListedAccount account) {
    if (account.disabled()) {
      return "Désactivé";
    }
    return account.activated() ? "Actif" : "Jamais activé";
  }
}
