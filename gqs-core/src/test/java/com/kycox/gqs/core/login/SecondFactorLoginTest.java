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

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.Username;
import com.kycox.gqs.core.totp.PendingTotp;
import com.kycox.gqs.core.totp.RecoveryCode;
import com.kycox.gqs.core.totp.SecondFactor;
import com.kycox.gqs.core.totp.StoredTotp;
import com.kycox.gqs.core.totp.TotpEnrolment;
import com.kycox.gqs.core.totp.TotpRegistry;
import com.kycox.gqs.core.totp.TotpRenewal;
import com.kycox.gqs.core.totp.TotpSecret;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class SecondFactorLoginTest {

  private static final AccountIdentity ALICE =
      new AccountIdentity(7, new Username("alice"), AccountRole.ADMIN, 1);
  /** Un code de secours bien formé ; le registre dit s'il est juste. */
  private static final String CODE = "ABCD-EFGH-2345-67AB";

  private static final TotpSecret SECRET = new TotpSecret("12345678901234567890123456789012".getBytes(StandardCharsets.US_ASCII));

  private final MutableClock clock = new MutableClock();
  private final MemoryAttemptStore store = new MemoryAttemptStore();
  private final LoginThrottle throttle = new LoginThrottle(store, clock);
  private final OneCodeRegistry registry = new OneCodeRegistry();
  private final SecondFactorLogin login = new SecondFactorLogin(throttle,
      new SecondFactor(registry, clock), new TotpEnrolment(registry, clock), new TotpRenewal(registry, clock));

  @Test
  void acceptsARightCodeAndCountsFromZeroAgain() {
    registry.knowsTheCode = true;

    assertThat(login.verify(ALICE, CODE)).isEqualTo(new LoginAnswer.Accepted<>(ALICE));
    assertThat(store.counters).isEmpty();
  }

  @Test
  void refusesAWrongCodeAndKeepsCounting() {
    assertThat(login.verify(ALICE, CODE)).isEqualTo(new LoginAnswer.Refused<>());
    assertThat(store.counters).containsOnlyKeys(LoginThrottle.key("second:", ALICE.username()));
  }

  @Test
  void checksNoCodeAfterTooManyAttempts() {
    for (int attempt = 0; attempt < 6; attempt++) {
      login.verify(ALICE, CODE);
    }
    int checked = registry.checked;
    registry.knowsTheCode = true;

    assertThat(login.verify(ALICE, CODE)).isInstanceOf(LoginAnswer.Delayed.class);
    assertThat(registry.checked).isEqualTo(checked);
  }

  @Test
  void changesThePhoneWithACodeOfTheNewSecretAndLimitsTheAttempts() throws GeneralSecurityException {
    registry.pending = SECRET;

    assertThat(login.changePhone(ALICE, 1, currentCode())).isEqualTo(new LoginAnswer.Accepted<>(4L));
    for (int attempt = 0; attempt < 6; attempt++) {
      assertThat(login.changePhone(ALICE, 1, "000000")).isEqualTo(new LoginAnswer.Refused<>());
    }
    assertThat(login.changePhone(ALICE, 1, currentCode())).isInstanceOf(LoginAnswer.Delayed.class);
  }

  @Test
  void limitsTheCodesThatActivateATotpToo() {
    for (int attempt = 0; attempt < 6; attempt++) {
      assertThat(login.activate(ALICE, "000000")).isEqualTo(new LoginAnswer.Refused<>());
    }

    assertThat(login.activate(ALICE, "000000")).isInstanceOf(LoginAnswer.Delayed.class);
  }

  @Test
  void activatesTheTotpWithARightCodeAndGivesTheRecoveryCodes() throws GeneralSecurityException {
    registry.pending = SECRET;
    throttle.countPassword(ALICE.username());

    LoginAnswer<List<RecoveryCode>> answer = login.activate(ALICE, currentCode());

    assertThat(answer).isInstanceOfSatisfying(LoginAnswer.Accepted.class,
        accepted -> assertThat((List<?>) accepted.value()).hasSize(10));
    assertThat(store.counters).isEmpty();
  }

  @Test
  void showsThePendingSecretAgainWithoutReplacingIt() {
    registry.pending = SECRET;

    assertThat(login.isEnrolled(ALICE)).isFalse();
    assertThat(login.pendingEnrolment(ALICE)).map(PendingTotp::secret).contains(SECRET);
    assertThat(login.startEnrolment(ALICE)).isEmpty();
  }

  @Test
  void hasNoPendingSecretOnceTheTotpIsActive() {
    registry.active = true;

    assertThat(login.isEnrolled(ALICE)).isTrue();
    assertThat(login.pendingEnrolment(ALICE)).isEmpty();
  }

  /** Le code du moment, calculé comme le fait l'application du téléphone (RFC 6238). */
  private String currentCode() throws GeneralSecurityException {
    Mac mac = Mac.getInstance("HmacSHA256");
    mac.init(new SecretKeySpec(SECRET.bytes(), "HmacSHA256"));
    byte[] digest = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(clock.instant().getEpochSecond() / 30).array());
    int value = ByteBuffer.wrap(digest, digest[digest.length - 1] & 0x0F, Integer.BYTES).getInt() & 0x7FFFFFFF;
    return String.format(Locale.ROOT, "%06d", value % 1_000_000);
  }

  /** Un registre qui connaît les codes de secours et, sur demande, un secret en attente. */
  private static final class OneCodeRegistry implements TotpRegistry {

    private int checked;
    private boolean knowsTheCode;
    private TotpSecret pending;
    private boolean active;

    @Override
    public boolean useRecoveryCode(long accountId, String codeHash) {
      checked++;
      return knowsTheCode;
    }

    @Override
    public boolean savePending(long accountId, TotpSecret secret) {
      return false;
    }

    @Override
    public Optional<StoredTotp> find(long accountId) {
      return Optional.ofNullable(pending).map(secret -> new StoredTotp(secret, false, 1));
    }

    @Override
    public boolean isActive(long accountId) {
      return active;
    }

    @Override
    public boolean activate(long accountId, long version, long step, List<String> recoveryCodeHashes) {
      return pending != null;
    }

    @Override
    public boolean acceptStep(long accountId, long version, long step) {
      return false;
    }

    @Override
    public OptionalLong saveReplacement(long accountId, TotpSecret secret) {
      return OptionalLong.empty();
    }

    @Override
    public Optional<StoredTotp> findReplacement(long accountId) {
      return find(accountId);
    }

    @Override
    public OptionalLong replace(long accountId, long version, long step, long expectedSessionVersion) {
      return OptionalLong.of(4);
    }

    @Override
    public OptionalLong replaceRecoveryCodes(long accountId, long expectedSessionVersion, List<String> hashes) {
      return OptionalLong.empty();
    }
  }
}
