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
import java.time.Instant;
import java.util.Optional;

/**
 * Le premier facteur. Un nom inconnu ou impossible coûte le même calcul qu'un mot de passe faux : le temps de réponse
 * ne dit pas quels comptes existent. Il ne donne aucun droit : le second facteur reste à vérifier.
 */
public final class PasswordLogin {

  /** Vérifié à la place d'un mot de passe que {@link Password} refuse, pour passer le même temps. */
  private static final String STAND_IN = "aucun-compte-ici";

  private final LoginThrottle throttle;
  private final AccountLookup accounts;
  private final PasswordVerifier verifier;
  private final String standInHash;

  public PasswordLogin(LoginThrottle throttle, AccountLookup accounts, PasswordHasher hasher,
      PasswordVerifier verifier) {
    this.throttle = throttle;
    this.accounts = accounts;
    this.verifier = verifier;
    try (Password standIn = new Password(STAND_IN.toCharArray())) {
      this.standInHash = hasher.hash(standIn);
    }
  }

  /** Ne garde pas {@code typedPassword} : l'appelant l'efface. */
  public LoginAnswer<AccountIdentity> attempt(String typedName, char[] typedPassword) {
    Optional<Instant> overall = throttle.countOverall();
    if (overall.isPresent()) {
      return new LoginAnswer.Delayed<>(overall.get());
    }
    Optional<Username> username = username(typedName);
    Optional<Instant> perAccount = username.flatMap(throttle::countPassword);
    if (perAccount.isPresent()) {
      return new LoginAnswer.Delayed<>(perAccount.get());
    }
    Optional<StoredAccount> account = username.flatMap(accounts::find);
    boolean matches = matches(typedPassword, account.map(StoredAccount::passwordHash).orElse(standInHash));
    // Un compte désactivé est refusé après le même calcul, sans le dire.
    return account.filter(found -> matches && !found.disabled())
        .<LoginAnswer<AccountIdentity>>map(found -> new LoginAnswer.Accepted<>(found.identity()))
        .orElseGet(LoginAnswer.Refused::new);
  }

  /** Le calcul a lieu même pour un mot de passe impossible. */
  private boolean matches(char[] typedPassword, String hash) {
    Optional<Password> typed = password(typedPassword);
    try (Password checked = typed.orElseGet(() -> new Password(STAND_IN.toCharArray()))) {
      boolean same = verifier.matches(checked, hash);
      return same && typed.isPresent();
    }
  }

  private static Optional<Username> username(String typed) {
    try {
      return Optional.of(new Username(typed));
    } catch (IllegalArgumentException _) {
      // Refusé comme un autre : la réponse ne dit pas pourquoi.
      return Optional.empty();
    }
  }

  private static Optional<Password> password(char[] typed) {
    try {
      return Optional.of(new Password(typed));
    } catch (IllegalArgumentException _) {
      // Refusé comme un autre : la réponse ne dit pas pourquoi.
      return Optional.empty();
    }
  }
}
