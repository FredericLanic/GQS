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
package com.kycox.gqs.cli;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PasswordPromptTest {

  @Test
  void readsWhatIsTypedOnATerminal() {
    PasswordPrompt prompt = PasswordPrompt.asking(true, String::toCharArray);

    assertThat(prompt.read("saisie")).hasValueSatisfying(typed -> assertThat(typed).isEqualTo("saisie".toCharArray()));
  }

  @Test
  void givesNothingWhenTheTypingIsAbandoned() {
    assertThat(PasswordPrompt.asking(true, label -> null).read("saisie")).isEmpty();
  }

  @Test
  void readsNothingWithoutATerminal() {
    PasswordPrompt prompt = PasswordPrompt.asking(false, label -> {
      throw new AssertionError("Rien ne doit être lu");
    });

    assertThat(prompt.read("saisie")).isEmpty();
  }
}
