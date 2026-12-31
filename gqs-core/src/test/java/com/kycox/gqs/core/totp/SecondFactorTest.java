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

import static com.kycox.gqs.core.totp.MemoryTotpRegistry.ACCOUNT;
import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class SecondFactorTest {

  private static final TotpSecret SECRET = new TotpSecret(new byte[20]);

  private final MemoryTotpRegistry registry = new MemoryTotpRegistry();
  private final SecondFactor factor =
      new SecondFactor(registry, Clock.fixed(Instant.ofEpochSecond(3000), ZoneOffset.UTC));
  private final RecoveryCode recovery = RecoveryCode.random(new SecureRandom());

  @Test
  void acceptsACodeOnlyOnce() {
    activate();

    assertThat(factor.consume(ACCOUNT, code(100))).isTrue();
    assertThat(factor.consume(ACCOUNT, code(100))).isFalse();
    assertThat(factor.consume(ACCOUNT, code(99))).isFalse();
    assertThat(factor.consume(ACCOUNT, code(101))).isTrue();
  }

  @Test
  void readsACodeTypedWithASpace() {
    activate();
    String code = code(100);

    assertThat(factor.consume(ACCOUNT, code.substring(0, 3) + " " + code.substring(3))).isTrue();
  }

  @Test
  void refusesAWrongCode() {
    activate();

    assertThat(factor.consume(ACCOUNT, code(98))).isFalse();
  }

  @Test
  void acceptsARecoveryCodeOnlyOnce() {
    activate();

    assertThat(factor.consume(ACCOUNT, recovery.display())).isTrue();
    assertThat(factor.consume(ACCOUNT, recovery.display())).isFalse();
  }

  @Test
  void refusesWhatIsNeitherKindOfCode() {
    activate();

    assertThat(factor.consume(ACCOUNT, "bonjour")).isFalse();
  }

  @Test
  void refusesACodeOfAPendingSecret() {
    registry.savePending(ACCOUNT, SECRET);

    assertThat(factor.consume(ACCOUNT, code(100))).isFalse();
    assertThat(registry.lastStep).isZero();
  }

  @Test
  void refusesAnAccountWithoutTotp() {
    assertThat(factor.consume(ACCOUNT, code(100))).isFalse();
  }

  private void activate() {
    registry.savePending(ACCOUNT, SECRET);
    registry.activate(ACCOUNT, 1, 0, List.of(recovery.hash()));
  }

  private static String code(long step) {
    return Totp.code(SECRET.bytes(), step);
  }
}
