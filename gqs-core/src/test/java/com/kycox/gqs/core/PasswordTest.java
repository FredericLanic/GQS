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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.ValueSource;

class PasswordTest {

  @ParameterizedTest
  @ValueSource(ints = {12, 128})
  void acceptsTheShortestAndTheLongest(int length) {
    assertThat(new Password("a".repeat(length).toCharArray()).characters()).hasSize(length);
  }

  @ParameterizedTest
  @ValueSource(ints = {0, 11, 129})
  void refusesTooShortOrTooLong(int length) {
    assertThatIllegalArgumentException().isThrownBy(() -> new Password("a".repeat(length).toCharArray()))
        .withMessage("Mot de passe refusé : de 12 à 128 caractères.");
  }

  @Test
  void givesTheSamePasswordForBothWaysOfTypingAnAccent() {
    Password decomposed = new Password("mot de passe\u0065\u0301".toCharArray());

    assertThat(decomposed.characters()).isEqualTo("mot de passe\u00e9".toCharArray());
  }

  @Test
  void keepsItsOwnCopyAndErasesItWhenClosed() {
    char[] typed = "un mot de passe".toCharArray();
    Password password = new Password(typed);
    typed[0] = 'X';
    password.characters()[1] = 'X';

    assertThat(password.characters()).isEqualTo("un mot de passe".toCharArray());
    assertThat(password).hasToString("********");

    password.close();

    assertThat(password.characters()).containsOnly('\0');
  }
}
