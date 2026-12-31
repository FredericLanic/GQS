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
package com.kycox.gqs.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class UsernameTest {

  @ParameterizedTest
  @ValueSource(strings = {"abc", "0.a_b-c", "abcdefghijklmnopqrstuvwxyz012345"})
  void acceptsSimpleNames(String name) {
    assertThat(new Username(name)).hasToString(name);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "ab", "abcdefghijklmnopqrstuvwxyz0123456", ".abc", "a b", "abc\n", "<script>", "frédéric"})
  void refusesOtherNamesWithoutRepeatingThem(String name) {
    assertThatIllegalArgumentException().isThrownBy(() -> new Username(name))
        .withMessageStartingWith("Nom de compte refusé : de 3 à 32");
  }

  @ParameterizedTest
  @ValueSource(strings = {"Alice", "ALICE"})
  void ignoresTheCase(String name) {
    assertThat(new Username(name)).isEqualTo(new Username("alice"));
  }
}
