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

import com.kycox.gqs.core.totp.PendingTotp;
import com.kycox.gqs.core.totp.RecoveryCode;
import com.kycox.gqs.core.totp.SecondFactor;
import com.kycox.gqs.core.totp.TotpEnrolment;
import com.kycox.gqs.core.totp.TotpRenewal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Supplier;

/**
 * Le second facteur, après un mot de passe accepté par {@link PasswordLogin} : un code, ou à la première connexion
 * l'activation du TOTP. Les essais sont limités par compte, à part de ceux du mot de passe.
 */
public final class SecondFactorLogin {

  private final LoginThrottle throttle;
  private final SecondFactor secondFactor;
  private final TotpEnrolment enrolment;
  private final TotpRenewal renewal;

  public SecondFactorLogin(LoginThrottle throttle, SecondFactor secondFactor, TotpEnrolment enrolment,
      TotpRenewal renewal) {
    this.throttle = throttle;
    this.secondFactor = secondFactor;
    this.enrolment = enrolment;
    this.renewal = renewal;
  }

  /** Faux à la première connexion : le TOTP reste à activer. */
  public boolean isEnrolled(AccountIdentity account) {
    return enrolment.isActive(account.id());
  }

  /** Un nouveau secret à activer, à la place du précédent : un secret déjà montré ne resservira pas. */
  public Optional<PendingTotp> startEnrolment(AccountIdentity account) {
    return enrolment.start(account.id(), account.username());
  }

  /** Le secret en attente, pour l'afficher de nouveau. */
  public Optional<PendingTotp> pendingEnrolment(AccountIdentity account) {
    return enrolment.pending(account.id(), account.username());
  }

  /** Un code TOTP ou un code de secours. */
  public LoginAnswer<AccountIdentity> verify(AccountIdentity account, String typedCode) {
    return limited(account, () -> Optional.of(account)
        .filter(candidate -> secondFactor.consume(candidate.id(), typedCode)));
  }

  /** Le premier code d'un secret en attente : il l'active et donne les codes de secours. */
  public LoginAnswer<List<RecoveryCode>> activate(AccountIdentity account, String typedCode) {
    return limited(account, () -> enrolment.confirm(account.id(), typedCode));
  }

  /**
   * Le code du nouveau téléphone : il remplace l'ancien et donne la nouvelle version des sessions. Les essais sont
   * comptés avec ceux des autres codes.
   */
  public LoginAnswer<Long> changePhone(AccountIdentity account, long replacementVersion, String typedCode) {
    return limited(account, () -> {
      OptionalLong version =
          renewal.confirm(account.id(), replacementVersion, typedCode, account.sessionVersion());
      return version.isPresent() ? Optional.of(version.getAsLong()) : Optional.empty();
    });
  }

  private <T> LoginAnswer<T> limited(AccountIdentity account, Supplier<Optional<T>> check) {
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
