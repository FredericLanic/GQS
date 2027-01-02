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
import com.kycox.gqs.core.Username;

/**
 * Remet un compte à la première connexion quand le téléphone et les codes de secours sont perdus. Le mot de passe change
 * toujours : qui le connaît avant l'activation choisit le téléphone (D78).
 */
public final class ResetAccount {

  private final PasswordHasher hasher;
  private final AccountRecovery accounts;
  private final LoginThrottle throttle;

  public ResetAccount(PasswordHasher hasher, AccountRecovery accounts, LoginThrottle throttle) {
    this.hasher = hasher;
    this.accounts = accounts;
    this.throttle = throttle;
  }

  /** Faux si ce nom n'existe pas. Les essais comptés sur ce nom sont oubliés. */
  public boolean reset(Username username, Password password) {
    boolean reset = accounts.reset(username, hasher.hash(password));
    if (reset) {
      throttle.forget(username);
    }
    return reset;
  }
}
