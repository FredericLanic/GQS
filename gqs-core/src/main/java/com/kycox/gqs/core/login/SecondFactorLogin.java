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

import com.kycox.gqs.core.totp.RecoveryCode;
import com.kycox.gqs.core.totp.SecondFactor;
import com.kycox.gqs.core.totp.TotpEnrolment;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Le second facteur, après un mot de passe accepté par {@link PasswordLogin} : un code, ou à la première connexion
 * l'activation du TOTP. Les essais sont limités par compte, à part de ceux du mot de passe.
 */
public final class SecondFactorLogin {

  private final LoginThrottle throttle;
  private final SecondFactor secondFactor;
  private final TotpEnrolment enrolment;

  public SecondFactorLogin(LoginThrottle throttle, SecondFactor secondFactor, TotpEnrolment enrolment) {
    this.throttle = throttle;
    this.secondFactor = secondFactor;
    this.enrolment = enrolment;
  }

  /** Un code TOTP ou un code de secours. */
  public LoginAnswer<StoredAccount> verify(StoredAccount account, String typedCode) {
    return limited(account, () -> Optional.of(account)
        .filter(candidate -> secondFactor.consume(candidate.id(), typedCode)));
  }

  /** Le premier code d'un secret en attente : il l'active et donne les codes de secours. */
  public LoginAnswer<List<RecoveryCode>> activate(StoredAccount account, String typedCode) {
    return limited(account, () -> enrolment.confirm(account.id(), typedCode));
  }

  private <T> LoginAnswer<T> limited(StoredAccount account, Supplier<Optional<T>> check) {
    Optional<Instant> delayed = throttle.countSecondFactor(account.username());
    if (delayed.isPresent()) {
      return new LoginAnswer.Delayed<>(delayed.get());
    }
    Optional<T> accepted = check.get();
    if (accepted.isEmpty()) {
      return new LoginAnswer.Refused<>();
    }
    throttle.forget(account.username());
    return new LoginAnswer.Accepted<>(accepted.get());
  }
}
