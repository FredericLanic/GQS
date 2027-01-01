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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.core.AccountException;
import com.kycox.gqs.core.Password;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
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

  @Test
  void matchesOnlyThePasswordOfTheHash() {
    String hash = hash(TYPED);

    assertThat(matches(TYPED, hash)).isTrue();
    assertThat(matches("un autre mot de passe", hash)).isFalse();
  }

  @Test
  void readsTheSettingsWrittenInTheHash() {
    String weaker = hash(TYPED).replace("m=19456,t=2", "m=1024,t=1");

    assertThat(matches(TYPED, weaker)).isFalse();
  }

  @Test
  void matchesAHashMadeWithOtherSettings() {
    byte[] salt = "sel de 16 octets".getBytes(StandardCharsets.UTF_8);
    Argon2BytesGenerator generator = new Argon2BytesGenerator();
    generator.init(new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
        .withVersion(Argon2Parameters.ARGON2_VERSION_13)
        .withMemoryAsKB(1024)
        .withIterations(1)
        .withParallelism(1)
        .withSalt(salt)
        .build());
    byte[] expected = new byte[32];
    generator.generateBytes(TYPED.getBytes(StandardCharsets.UTF_8), expected);
    Base64.Encoder base64 = Base64.getEncoder().withoutPadding();

    assertThat(matches(TYPED,
        "$argon2id$v=19$m=1024,t=1,p=1$" + base64.encodeToString(salt) + "$" + base64.encodeToString(expected)))
        .isTrue();
  }

  @Test
  void refusesAHashItCannotReadOrAfford() {
    String good = hash(TYPED);

    for (String bad : List.of("", "clair", good.replace("argon2id", "argon2i"), good.replace("m=19456", "m=999999"),
        good.replace("t=2", "t=99"), good.replace("t=2", "t=0"), good.replace("p=1", "p=9"),
        good.replace("p=1", "p=0"), good.replace("m=19456", "m=1"))) {
      assertThatThrownBy(() -> matches(TYPED, bad)).isInstanceOf(AccountException.class);
    }
  }

  private boolean matches(String typed, String hash) {
    try (Password password = new Password(typed.toCharArray())) {
      return hasher.matches(password, hash);
    }
  }

  private String hash(String typed) {
    try (Password password = new Password(typed.toCharArray())) {
      return hasher.hash(password);
    }
  }
}
