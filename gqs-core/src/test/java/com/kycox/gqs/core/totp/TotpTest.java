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

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.core.Username;
import java.time.Instant;
import java.util.List;
import java.util.OptionalLong;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

class TotpTest {

  /** La clé des exemples des RFC 4226 et 6238 (SHA-1). */
  private static final byte[] KEY = "12345678901234567890".getBytes(US_ASCII);
  private static final TotpSecret SECRET = new TotpSecret(KEY);
  /** Début du pas 100. */
  private static final Instant NOW = Instant.ofEpochSecond(3000);

  @Test
  void givesTheCodesOfRfc4226() {
    assertThat(LongStream.range(0, 10).mapToObj(step -> Totp.code(KEY, step))).containsExactly("755224", "287082",
        "359152", "969429", "338314", "254676", "287922", "162583", "399871", "520489");
  }

  /** Les exemples de la RFC 6238 ont 8 chiffres : les 6 derniers sont ceux d'un code à 6 chiffres. */
  @Test
  void givesTheCodesOfRfc6238() {
    List<Long> seconds = List.of(59L, 1111111109L, 1111111111L, 1234567890L, 2000000000L, 20000000000L);

    assertThat(seconds).map(second -> Totp.code(KEY, second / 30))
        .containsExactly("287082", "081804", "050471", "005924", "279037", "353130");
  }

  @Test
  void acceptsTheCurrentStepAndItsTwoNeighbours() {
    for (long step = 99; step <= 101; step++) {
      assertThat(match(Totp.code(KEY, step), NOW)).hasValue(step);
    }
  }

  @Test
  void refusesAStepTooOldOrTooNew() {
    assertThat(match(Totp.code(KEY, 98), NOW)).isEmpty();
    assertThat(match(Totp.code(KEY, 102), NOW)).isEmpty();
  }

  @Test
  void changesOfStepEveryThirtySeconds() {
    assertThat(match(Totp.code(KEY, 101), NOW.minusSeconds(1))).isEmpty();
    assertThat(match(Totp.code(KEY, 101), NOW.plusSeconds(29))).hasValue(101);
    assertThat(match(Totp.code(KEY, 99), NOW.plusSeconds(30))).isEmpty();
  }

  @Test
  void refusesAWrongCode() {
    assertThat(match("000000", NOW)).isEmpty();
    assertThat(match("", NOW)).isEmpty();
  }

  @Test
  void recognisesTheShapeOfACode() {
    assertThat(Totp.looksLikeACode("012345")).isTrue();
    assertThat(List.of("12345", "1234567", "12345a", "")).noneMatch(Totp::looksLikeACode);
  }

  @Test
  void describesTheAccountToAnAuthenticatorApplication() {
    assertThat(Totp.authenticatorUri(SECRET, new Username("alice"))).isEqualTo(
        "otpauth://totp/GQS:alice?secret=GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ&issuer=GQS&algorithm=SHA1&digits=6&period=30");
  }

  private static OptionalLong match(String code, Instant now) {
    return Totp.matchingStep(SECRET, code, now);
  }
}
