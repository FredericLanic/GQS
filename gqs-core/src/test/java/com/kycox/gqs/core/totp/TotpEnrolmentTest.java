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

import com.kycox.gqs.core.Username;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class TotpEnrolmentTest {

  private static final Username ALICE = new Username("alice");

  private final MemoryTotpRegistry registry = new MemoryTotpRegistry();
  private final TotpEnrolment enrolment =
      new TotpEnrolment(registry, Clock.fixed(Instant.ofEpochSecond(3000), ZoneOffset.UTC));

  @Test
  void keepsAPendingSecretAndDescribesIt() {
    PendingTotp pending = enrolment.start(ACCOUNT, ALICE).orElseThrow();

    assertThat(registry.stored.secret()).isSameAs(pending.secret());
    assertThat(registry.stored.active()).isFalse();
    assertThat(pending.uri()).startsWith("otpauth://totp/GQS:alice?secret=" + pending.secret().base32());
  }

  @Test
  void showsThePendingSecretAgainUntilTheTotpIsActive() {
    assertThat(enrolment.pending(ACCOUNT, ALICE)).isEmpty();
    PendingTotp started = enrolment.start(ACCOUNT, ALICE).orElseThrow();

    assertThat(enrolment.isActive(ACCOUNT)).isFalse();
    assertThat(enrolment.pending(ACCOUNT, ALICE)).contains(started);
    enrolment.confirm(ACCOUNT, code(100));
    assertThat(enrolment.isActive(ACCOUNT)).isTrue();
    assertThat(enrolment.pending(ACCOUNT, ALICE)).isEmpty();
  }

  @Test
  void activatesWithARightCodeAndGivesTenRecoveryCodesOnce() {
    enrolment.start(ACCOUNT, ALICE);

    List<RecoveryCode> codes = enrolment.confirm(ACCOUNT, spaced(code(101))).orElseThrow();

    assertThat(registry.stored.active()).isTrue();
    assertThat(registry.lastStep).isEqualTo(101);
    assertThat(codes).extracting(RecoveryCode::display).hasSize(10).doesNotHaveDuplicates();
    assertThat(registry.unusedHashes).containsExactlyInAnyOrderElementsOf(codes.stream().map(RecoveryCode::hash).toList());
  }

  @Test
  void doesNotTryToActivateAnActiveTotpAgain() {
    enrolment.start(ACCOUNT, ALICE);
    enrolment.confirm(ACCOUNT, code(100));
    registry.beforeActivation = () -> {
      throw new AssertionError("activation d'un TOTP déjà actif");
    };

    assertThat(enrolment.confirm(ACCOUNT, code(101))).isEmpty();
  }

  @Test
  void staysPendingAfterAWrongCode() {
    enrolment.start(ACCOUNT, ALICE);

    assertThat(enrolment.confirm(ACCOUNT, code(102))).isEmpty();
    assertThat(registry.stored.active()).isFalse();
  }

  @Test
  void hasNothingToConfirmBeforeTheStart() {
    assertThat(enrolment.confirm(ACCOUNT, "000000")).isEmpty();
  }

  @Test
  void neverReplacesAnActiveTotp() {
    enrolment.start(ACCOUNT, ALICE);
    enrolment.confirm(ACCOUNT, code(100));
    TotpSecret active = registry.stored.secret();

    assertThat(enrolment.start(ACCOUNT, ALICE)).isEmpty();
    assertThat(registry.stored.secret()).isSameAs(active);
  }

  /** Un autre essai a remplacé le secret entre la lecture et l'activation. */
  @Test
  void givesNoCodeWhenTheSecretHasChangedMeanwhile() {
    enrolment.start(ACCOUNT, ALICE);
    String code = code(100);
    registry.beforeActivation = () -> registry.savePending(ACCOUNT, new TotpSecret(new byte[32]));

    assertThat(enrolment.confirm(ACCOUNT, code)).isEmpty();
    assertThat(registry.stored.active()).isFalse();
  }

  private String code(long step) {
    return Totp.code(registry.stored.secret().bytes(), step);
  }

  private static String spaced(String code) {
    return code.substring(0, 3) + " " + code.substring(3);
  }
}
