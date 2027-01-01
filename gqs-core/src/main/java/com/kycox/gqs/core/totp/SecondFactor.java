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

import java.time.Clock;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Vérifie le second facteur d'un compte : un code TOTP ou un code de secours, qui ne sert qu'une fois. Le nombre
 * d'essais n'est pas limité ici : l'appelant doit le faire (W4c).
 */
public final class SecondFactor {

  private final TotpRegistry registry;
  private final Clock clock;

  public SecondFactor(TotpRegistry registry, Clock clock) {
    this.registry = registry;
    this.clock = clock;
  }

  /** Vrai si le code est bon. Il est alors consommé : il ne servira plus. */
  public boolean consume(long accountId, String typed) {
    String code = Totp.withoutSpaces(typed);
    if (Totp.looksLikeACode(code)) {
      return acceptsTotp(accountId, code);
    }
    // Sans lire le secret : un code de secours marche encore si la clé de chiffrement est perdue.
    return RecoveryCode.parse(typed)
        .map(recovery -> registry.useRecoveryCode(accountId, recovery.hash()))
        .orElse(false);
  }

  private boolean acceptsTotp(long accountId, String code) {
    Optional<StoredTotp> active = registry.find(accountId).filter(StoredTotp::active);
    return active.map(totp -> accepts(accountId, totp, code)).orElse(false);
  }

  private boolean accepts(long accountId, StoredTotp totp, String code) {
    OptionalLong step = Totp.matchingStep(totp.secret(), code, clock.instant());
    return step.isPresent() && registry.acceptStep(accountId, totp.version(), step.getAsLong());
  }
}
