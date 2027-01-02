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

/**
 * Avant un changement sensible, une session ouverte ne suffit pas : le mot de passe puis un code sont redemandés, avec
 * les mêmes limites d'essais qu'à la connexion.
 */
public final class Reauthentication {

  private final PasswordLogin passwords;
  private final SecondFactorLogin secondFactor;

  public Reauthentication(PasswordLogin passwords, SecondFactorLogin secondFactor) {
    this.passwords = passwords;
    this.secondFactor = secondFactor;
  }

  /**
   * {@code account} est celui de la session : un mot de passe accepté d'une autre version (changé ou remis à zéro depuis)
   * est refusé. Ne garde pas {@code typedPassword} : l'appelant l'efface.
   */
  public LoginAnswer<AccountIdentity> confirm(AccountIdentity account, char[] typedPassword, String typedCode) {
    return switch (passwords.attempt(account.username().value(), typedPassword)) {
      case LoginAnswer.Accepted<AccountIdentity> accepted
          when accepted.value().id() == account.id()
              && accepted.value().sessionVersion() == account.sessionVersion() ->
          secondFactor.verify(account, typedCode);
      case LoginAnswer.Delayed<AccountIdentity> delayed -> delayed;
      default -> new LoginAnswer.Refused<>();
    };
  }
}
