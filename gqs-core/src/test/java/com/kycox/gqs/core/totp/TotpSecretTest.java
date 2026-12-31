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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import org.junit.jupiter.api.Test;

class TotpSecretTest {

  @Test
  void demandsThirtyTwoBytes() {
    assertThatThrownBy(() -> new TotpSecret(new byte[31])).isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Secret TOTP refusé : 32 octets attendus.");
    assertThatThrownBy(() -> new TotpSecret(new byte[33])).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void cannotBeChangedFromOutside() {
    byte[] given = new byte[32];
    TotpSecret secret = new TotpSecret(given);

    given[0] = 1;
    secret.bytes()[1] = 1;

    assertThat(secret.bytes()).containsOnly(0);
  }

  @Test
  void drawsADifferentSecretEachTime() {
    SecureRandom random = new SecureRandom();

    assertThat(TotpSecret.random(random).bytes()).isNotEqualTo(TotpSecret.random(random).bytes())
        .isNotEqualTo(new byte[32]);
  }

  @Test
  void isWrittenInBase32() {
    assertThat(new TotpSecret(new byte[32]).base32()).isEqualTo("A".repeat(52));
  }

  @Test
  void isNeverShown() {
    TotpSecret secret = new TotpSecret(new byte[32]);

    assertThat(secret).hasToString("********");
    assertThat(new PendingTotp(secret, "otpauth://totp/secret")).hasToString("PendingTotp[********]");
  }
}
