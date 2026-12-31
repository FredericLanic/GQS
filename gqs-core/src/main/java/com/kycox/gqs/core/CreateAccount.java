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
package com.kycox.gqs.core;

/** Crée un compte : seule l'empreinte du mot de passe est enregistrée. */
public final class CreateAccount {

  private final PasswordHasher hasher;
  private final AccountRegistry accounts;

  public CreateAccount(PasswordHasher hasher, AccountRegistry accounts) {
    this.hasher = hasher;
    this.accounts = accounts;
  }

  /** Le numéro du compte créé. */
  public long create(Username username, Password password, AccountRole role) {
    return accounts.register(username, hasher.hash(password), role);
  }
}
