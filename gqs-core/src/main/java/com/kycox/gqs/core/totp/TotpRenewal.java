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

/** Renouvelle un TOTP actif : un nouveau téléphone, ou de nouveaux codes de secours. */
public final class TotpRenewal {

  private final TotpRegistry registry;
  private final Clock clock;
  private final SecureRandom random = new SecureRandom();

  public TotpRenewal(TotpRegistry registry, Clock clock) {
    this.registry = registry;
    this.clock = clock;
  }

  /** Un nouveau secret à confirmer ; rend sa version, vide sans TOTP actif. L'ancien reste valable jusque-là. */
  public OptionalLong start(long accountId) {
    return registry.saveReplacement(accountId, TotpSecret.random(random));
  }

  /** Le secret de cette version, s'il attend encore : une autre session n'a pas à voir le sien, ni l'inverse. */
  public Optional<PendingTotp> pending(long accountId, Username username, long version) {
    return replacement(accountId, version)
        .map(totp -> new PendingTotp(totp.secret(), Totp.authenticatorUri(totp.secret(), username)));
  }

  /** Remplace le téléphone si le code vient du secret de cette version. Comme {@link TotpRegistry#replace}. */
  public OptionalLong confirm(long accountId, long version, String typedCode, long expectedSessionVersion) {
    Optional<StoredTotp> pending = replacement(accountId, version);
    if (pending.isEmpty()) {
      return OptionalLong.empty();
    }
    OptionalLong step =
        Totp.matchingStep(pending.get().secret(), Totp.withoutSpaces(typedCode), clock.instant());
    return step.isPresent()
        ? registry.replace(accountId, version, step.getAsLong(), expectedSessionVersion)
        : OptionalLong.empty();
  }

  private Optional<StoredTotp> replacement(long accountId, long version) {
    return registry.findReplacement(accountId).filter(totp -> totp.version() == version);
  }

  /** De nouveaux codes de secours, montrés une seule fois, et la nouvelle version des sessions. */
  public record RenewedCodes(List<RecoveryCode> codes, long sessionVersion) {
  }

  /** Les anciens codes ne valent plus. Comme {@link TotpRegistry#replaceRecoveryCodes}. */
  public Optional<RenewedCodes> renewRecoveryCodes(long accountId, long expectedSessionVersion) {
    List<RecoveryCode> codes = RecoveryCode.batch(random);
    OptionalLong version = registry.replaceRecoveryCodes(accountId, expectedSessionVersion,
        codes.stream().map(RecoveryCode::hash).toList());
    return version.isPresent() ? Optional.of(new RenewedCodes(codes, version.getAsLong())) : Optional.empty();
  }
}
