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
package com.kycox.gqs.core.totp;

import com.kycox.gqs.core.Username;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.stream.Stream;

/** Active le TOTP d'un compte en deux temps : un secret en attente, puis un premier code qui le confirme. */
public final class TotpEnrolment {

  static final int RECOVERY_CODES = 10;

  private final TotpRegistry registry;
  private final Clock clock;
  private final SecureRandom random = new SecureRandom();

  public TotpEnrolment(TotpRegistry registry, Clock clock) {
    this.registry = registry;
    this.clock = clock;
  }

  public boolean isActive(long accountId) {
    return registry.isActive(accountId);
  }

  /** Un nouveau secret en attente ; vide si le compte a déjà un TOTP actif. */
  public Optional<PendingTotp> start(long accountId, Username username) {
    TotpSecret secret = TotpSecret.random(random);
    if (!registry.savePending(accountId, secret)) {
      return Optional.empty();
    }
    return Optional.of(new PendingTotp(secret, Totp.authenticatorUri(secret, username)));
  }

  /** Le secret encore en attente, pour le montrer de nouveau sans le remplacer. */
  public Optional<PendingTotp> pending(long accountId, Username username) {
    return registry.find(accountId)
        .filter(totp -> !totp.active())
        .map(totp -> new PendingTotp(totp.secret(), Totp.authenticatorUri(totp.secret(), username)));
  }

  /**
   * Active le TOTP si le code est juste. Les codes de secours rendus ne sont montrés qu'ici : seules leurs empreintes
   * sont gardées.
   */
  public Optional<List<RecoveryCode>> confirm(long accountId, String typedCode) {
    Optional<StoredTotp> pending = registry.find(accountId).filter(totp -> !totp.active());
    return pending.flatMap(totp -> activate(accountId, totp, Totp.withoutSpaces(typedCode)));
  }

  private Optional<List<RecoveryCode>> activate(long accountId, StoredTotp pending, String code) {
    OptionalLong step = Totp.matchingStep(pending.secret(), code, clock.instant());
    if (step.isEmpty()) {
      return Optional.empty();
    }
    List<RecoveryCode> codes = Stream.generate(() -> RecoveryCode.random(random)).limit(RECOVERY_CODES).toList();
    List<String> hashes = codes.stream().map(RecoveryCode::hash).toList();
    boolean activated = registry.activate(accountId, pending.version(), step.getAsLong(), hashes);
    return activated ? Optional.of(codes) : Optional.empty();
  }
}
