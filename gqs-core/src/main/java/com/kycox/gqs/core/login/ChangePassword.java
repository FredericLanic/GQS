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

import com.kycox.gqs.core.Password;
import com.kycox.gqs.core.PasswordHasher;
import java.util.OptionalLong;

/** Change le mot de passe d'un compte, après que son titulaire s'est de nouveau identifié ({@link Reauthentication}). */
public final class ChangePassword {

  private final PasswordHasher hasher;
  private final AccountCredentials accounts;

  public ChangePassword(PasswordHasher hasher, AccountCredentials accounts) {
    this.hasher = hasher;
    this.accounts = accounts;
  }

  /** Comme {@link AccountCredentials#changePassword}. */
  public OptionalLong change(AccountIdentity account, Password password) {
    return accounts.changePassword(account.id(), account.sessionVersion(), hasher.hash(password));
  }
}
