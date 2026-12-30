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
package com.kycox.gqs.adapters.password;

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.core.Password;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;
import org.junit.jupiter.api.Test;

class Argon2PasswordHasherTest {

  private static final String TYPED = "un mot de passe à é";

  private final Argon2PasswordHasher hasher = new Argon2PasswordHasher();

  @Test
  void writesAnArgon2idHashWithItsSettings() {
    assertThat(hash(TYPED)).matches("\\$argon2id\\$v=19\\$m=19456,t=2,p=1\\$[A-Za-z0-9+/]{22}\\$[A-Za-z0-9+/]{43}");
  }

  @Test
  void saltsEveryHash() {
    assertThat(hash(TYPED)).isNotEqualTo(hash(TYPED));
  }

  @Test
  void canBeCheckedFromTheHashAlone() {
    String[] parts = hash(TYPED).split("\\$");
    Argon2BytesGenerator generator = new Argon2BytesGenerator();
    generator.init(new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
        .withVersion(Argon2Parameters.ARGON2_VERSION_13)
        .withMemoryAsKB(19456)
        .withIterations(2)
        .withParallelism(1)
        .withSalt(Base64.getDecoder().decode(parts[4]))
        .build());
    byte[] expected = new byte[32];
    generator.generateBytes(TYPED.getBytes(StandardCharsets.UTF_8), expected);

    assertThat(Base64.getDecoder().decode(parts[5])).isEqualTo(expected);
  }

  private String hash(String typed) {
    try (Password password = new Password(typed.toCharArray())) {
      return hasher.hash(password);
    }
  }
}
