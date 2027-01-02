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

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.core.Username;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

class TotpRenewalTest {

  private static final Username ALICE = new Username("alice");
  private static final Instant NOW = Instant.parse("2027-01-01T10:00:00Z");
  private static final TotpSecret OLD =
      new TotpSecret("12345678901234567890123456789012".getBytes(java.nio.charset.StandardCharsets.US_ASCII));

  private final MemoryTotpRegistry registry = new MemoryTotpRegistry();
  private final TotpRenewal renewal = new TotpRenewal(registry, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void replacesThePhoneOnlyWithACodeOfTheNewSecret() {
    activateTheOldSecret();
    long first = renewal.start(MemoryTotpRegistry.ACCOUNT).orElseThrow();
    long version = renewal.start(MemoryTotpRegistry.ACCOUNT).orElseThrow();
    TotpSecret shown = renewal.pending(MemoryTotpRegistry.ACCOUNT, ALICE, version).orElseThrow().secret();

    // La première demande, remplacée, ne voit ni ne confirme le secret de la seconde.
    assertThat(renewal.pending(MemoryTotpRegistry.ACCOUNT, ALICE, first)).isEmpty();
    assertThat(confirm(first, codeOf(shown))).isEmpty();
    assertThat(confirm(version, codeOf(OLD))).isEmpty();
    assertThat(registry.stored.secret()).isEqualTo(OLD);
    assertThat(confirm(version, codeOf(shown))).hasValue(2);

    assertThat(registry.stored.secret().bytes()).isEqualTo(shown.bytes());
    assertThat(renewal.pending(MemoryTotpRegistry.ACCOUNT, ALICE, version)).isEmpty();
    assertThat(confirm(version, codeOf(shown))).isEmpty();
  }

  @Test
  void renewsTenRecoveryCodesAndForgetsTheOldOnes() {
    activateTheOldSecret();
    registry.unusedHashes.add("ancien");

    TotpRenewal.RenewedCodes renewed = renewal.renewRecoveryCodes(MemoryTotpRegistry.ACCOUNT, 1).orElseThrow();

    assertThat(renewed.sessionVersion()).isEqualTo(2);
    assertThat(renewed.codes()).hasSize(10);
    assertThat(registry.unusedHashes)
        .containsExactlyInAnyOrderElementsOf(renewed.codes().stream().map(RecoveryCode::hash).toList());
  }

  @Test
  void renewsNothingWithoutAnActiveTotp() {
    assertThat(renewal.start(MemoryTotpRegistry.ACCOUNT)).isEmpty();
    assertThat(renewal.renewRecoveryCodes(MemoryTotpRegistry.ACCOUNT, 1)).isEmpty();
  }

  private OptionalLong confirm(long version, String code) {
    return renewal.confirm(MemoryTotpRegistry.ACCOUNT, version, code, 1);
  }

  private void activateTheOldSecret() {
    registry.savePending(MemoryTotpRegistry.ACCOUNT, OLD);
    registry.activate(MemoryTotpRegistry.ACCOUNT, 1, 0, List.of());
  }

  private static String codeOf(TotpSecret secret) {
    return Totp.code(secret.bytes(), NOW.getEpochSecond() / 30);
  }
}
