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
package com.kycox.gqs.adapters.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.core.AccountException;
import com.kycox.gqs.core.totp.TotpSecret;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class SecretCipherTest {

  private static final TotpSecret SECRET = new TotpSecret("12345678901234567890123456789012".getBytes());

  private final SecretCipher cipher = new SecretCipher(new byte[32]);

  @Test
  void givesTheSecretBack() {
    assertThat(cipher.decrypt(cipher.encrypt(SECRET, 1), 1).bytes()).isEqualTo(SECRET.bytes());
  }

  @Test
  void neverWritesTheSameTwice() {
    assertThat(cipher.encrypt(SECRET, 1)).hasSize(61).isNotEqualTo(cipher.encrypt(SECRET, 1));
  }

  @Test
  void refusesTheSecretOfAnotherAccount() {
    assertUnreadable(cipher, cipher.encrypt(SECRET, 1), 2);
  }

  @Test
  void refusesAnotherKey() {
    byte[] other = new byte[32];
    other[0] = 1;

    assertUnreadable(new SecretCipher(other), cipher.encrypt(SECRET, 1), 1);
  }

  @Test
  void refusesAnyAlteredByte() {
    byte[] encrypted = cipher.encrypt(SECRET, 1);
    for (int index = 0; index < encrypted.length; index++) {
      byte[] altered = encrypted.clone();
      altered[index] ^= 1;

      assertUnreadable(cipher, altered, 1);
    }
  }

  @Test
  void refusesATruncatedValue() {
    byte[] encrypted = cipher.encrypt(SECRET, 1);

    assertUnreadable(cipher, new byte[0], 1);
    assertUnreadable(cipher, Arrays.copyOf(encrypted, 13), 1);
    assertUnreadable(cipher, Arrays.copyOf(encrypted, 60), 1);
  }

  @Test
  void demandsAKeyOfThirtyTwoBytes() {
    assertThatThrownBy(() -> new SecretCipher(new byte[16])).isInstanceOf(IllegalArgumentException.class);
  }

  private static void assertUnreadable(SecretCipher reader, byte[] encrypted, long accountId) {
    assertThatThrownBy(() -> reader.decrypt(encrypted, accountId)).isInstanceOf(AccountException.class)
        .hasMessageStartingWith("Secret TOTP du compte " + accountId + " illisible");
  }
}
