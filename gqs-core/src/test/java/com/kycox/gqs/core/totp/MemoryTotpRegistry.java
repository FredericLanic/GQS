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

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Le registre d'un seul compte, en mémoire. */
final class MemoryTotpRegistry implements TotpRegistry {

  static final long ACCOUNT = 7;

  StoredTotp stored;
  long lastStep;
  final Set<String> unusedHashes = new HashSet<>();
  /** Ce qu'une autre demande fait juste avant l'activation. */
  Runnable beforeActivation = () -> { };

  @Override
  public boolean savePending(long accountId, TotpSecret secret) {
    if (accountId != ACCOUNT || stored != null && stored.active()) {
      return false;
    }
    stored = new StoredTotp(secret, false, stored == null ? 1 : stored.version() + 1);
    return true;
  }

  @Override
  public Optional<StoredTotp> find(long accountId) {
    return accountId == ACCOUNT ? Optional.ofNullable(stored) : Optional.empty();
  }

  @Override
  public boolean isActive(long accountId) {
    return find(accountId).filter(StoredTotp::active).isPresent();
  }

  @Override
  public boolean activate(long accountId, long version, long step, List<String> recoveryCodeHashes) {
    beforeActivation.run();
    if (accountId != ACCOUNT || stored.active() || stored.version() != version) {
      return false;
    }
    stored = new StoredTotp(stored.secret(), true, version);
    lastStep = step;
    unusedHashes.addAll(recoveryCodeHashes);
    return true;
  }

  @Override
  public boolean acceptStep(long accountId, long step) {
    if (accountId != ACCOUNT || step <= lastStep) {
      return false;
    }
    lastStep = step;
    return true;
  }

  @Override
  public boolean useRecoveryCode(long accountId, String codeHash) {
    return accountId == ACCOUNT && unusedHashes.remove(codeHash);
  }
}
