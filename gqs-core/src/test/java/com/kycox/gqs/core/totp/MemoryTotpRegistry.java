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
import java.util.OptionalLong;
import java.util.Set;

/** Le registre d'un seul compte, en mémoire. */
final class MemoryTotpRegistry implements TotpRegistry {

  static final long ACCOUNT = 7;

  StoredTotp stored;
  long lastStep;
  StoredTotp replacement;
  long sessionVersion = 1;
  private long replacements;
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
  public boolean acceptStep(long accountId, long version, long step) {
    if (accountId != ACCOUNT || stored != null && stored.version() != version || step <= lastStep) {
      return false;
    }
    lastStep = step;
    return true;
  }

  @Override
  public OptionalLong saveReplacement(long accountId, TotpSecret secret) {
    if (!isActive(accountId)) {
      return OptionalLong.empty();
    }
    replacement = new StoredTotp(secret, false, ++replacements);
    return OptionalLong.of(replacements);
  }

  @Override
  public Optional<StoredTotp> findReplacement(long accountId) {
    return accountId == ACCOUNT ? Optional.ofNullable(replacement) : Optional.empty();
  }

  @Override
  public OptionalLong replace(long accountId, long version, long step, long expectedSessionVersion) {
    if (accountId != ACCOUNT || replacement == null || replacement.version() != version
        || expectedSessionVersion != sessionVersion) {
      return OptionalLong.empty();
    }
    stored = new StoredTotp(replacement.secret(), true, stored.version() + 1);
    replacement = null;
    lastStep = step;
    return OptionalLong.of(++sessionVersion);
  }

  @Override
  public OptionalLong replaceRecoveryCodes(long accountId, long expectedSessionVersion,
      List<String> recoveryCodeHashes) {
    if (!isActive(accountId) || expectedSessionVersion != sessionVersion) {
      return OptionalLong.empty();
    }
    unusedHashes.clear();
    unusedHashes.addAll(recoveryCodeHashes);
    return OptionalLong.of(++sessionVersion);
  }

  @Override
  public boolean useRecoveryCode(long accountId, String codeHash) {
    return accountId == ACCOUNT && unusedHashes.remove(codeHash);
  }
}
