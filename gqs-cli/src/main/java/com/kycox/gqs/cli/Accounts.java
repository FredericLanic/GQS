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
package com.kycox.gqs.cli;

import com.kycox.gqs.core.CreateAccount;
import com.kycox.gqs.core.login.LoginThrottle;
import com.kycox.gqs.core.login.ResetAccount;

/** Ce qu'il faut aux commandes des comptes du site. */
record Accounts(CreateAccount creation, PasswordPrompt prompt, LoginThrottle throttle, ResetAccount recovery) {
}
