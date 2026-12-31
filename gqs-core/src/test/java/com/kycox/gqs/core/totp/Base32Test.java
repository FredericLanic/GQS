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

import org.junit.jupiter.api.Test;

class Base32Test {

  /** Les exemples de la RFC 4648, sans leur remplissage. */
  @Test
  void writesTheExamplesOfTheRfc() {
    assertThat(encode("")).isEmpty();
    assertThat(encode("f")).isEqualTo("MY");
    assertThat(encode("fo")).isEqualTo("MZXQ");
    assertThat(encode("foo")).isEqualTo("MZXW6");
    assertThat(encode("foob")).isEqualTo("MZXW6YQ");
    assertThat(encode("fooba")).isEqualTo("MZXW6YTB");
    assertThat(encode("foobar")).isEqualTo("MZXW6YTBOI");
  }

  @Test
  void readsBytesAsUnsigned() {
    assertThat(Base32.encode(new byte[] {-1, -1, -1, -1, -1})).isEqualTo("77777777");
    assertThat(Base32.encode(new byte[] {-128})).isEqualTo("QA");
  }

  private static String encode(String text) {
    return Base32.encode(text.getBytes(US_ASCII));
  }
}
