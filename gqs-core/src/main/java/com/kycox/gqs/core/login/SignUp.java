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

import com.kycox.gqs.core.AccountRegistry;
import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.CreateAccount;
import com.kycox.gqs.core.Password;
import com.kycox.gqs.core.PasswordHasher;
import com.kycox.gqs.core.Username;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * L'inscription libre (D73). Elle ne crée que des utilisateurs : aucun rôle n'est demandé. Le nombre d'inscriptions est
 * limité, et compté avant le calcul de l'empreinte. Les comptes jamais activés depuis un jour sont d'abord supprimés.
 */
public final class SignUp {

  /** Le temps laissé pour activer le TOTP avant que le nom redevienne libre. */
  static final Duration ACTIVATION_DELAY = Duration.ofHours(24);

  /** La version des sessions d'un compte qui vient d'être créé. */
  static final long NEW_SESSION_VERSION = 1;

  private final LoginThrottle throttle;
  private final CreateAccount creation;
  private final AbandonedAccounts abandoned;
  private final Clock clock;

  public SignUp(LoginThrottle throttle, PasswordHasher hasher, AccountRegistry accounts,
      AbandonedAccounts abandoned, Clock clock) {
    this.throttle = throttle;
    this.creation = new CreateAccount(hasher, accounts);
    this.abandoned = abandoned;
    this.clock = clock;
  }

  /** Ce que donne une inscription. */
  public sealed interface Outcome {

    /** Le compte est créé ; son TOTP reste à activer. */
    record Created(AccountIdentity account) implements Outcome {
    }

    /** Trop d'inscriptions : réessayer à partir de cet instant. */
    record Delayed(Instant until) implements Outcome {
    }
  }

  /**
   * Le compte créé ou l'attente imposée. Lève une
   * {@link com.kycox.gqs.core.UsernameTakenException} si le nom est pris.
   */
  public Outcome register(Username username, Password password) {
    Optional<Instant> delayed = throttle.countSignUp();
    if (delayed.isPresent()) {
      return new Outcome.Delayed(delayed.get());
    }
    abandoned.removeNeverActivated(clock.instant().minus(ACTIVATION_DELAY));
    long id = creation.create(username, password, AccountRole.USER);
    return new Outcome.Created(new AccountIdentity(id, username, AccountRole.USER, NEW_SESSION_VERSION));
  }
}
