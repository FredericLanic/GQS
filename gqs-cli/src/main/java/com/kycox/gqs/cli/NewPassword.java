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

import com.kycox.gqs.core.Password;
import java.util.Arrays;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.ParameterException;

/** Un nouveau mot de passe, saisi deux fois sur le terminal, pour les commandes des comptes. */
final class NewPassword {

  private final PasswordPrompt prompt;
  private final CommandSpec spec;
  private final String nothingDone;

  /** @param nothingDone ce que dit le refus de ce qui n'a pas été fait */
  NewPassword(PasswordPrompt prompt, CommandSpec spec, String nothingDone) {
    this.prompt = prompt;
    this.spec = spec;
    this.nothingDone = nothingDone;
  }

  /** L'appelant le ferme, ce qui l'efface. */
  Password askTwice() {
    char[] first = ask("Mot de passe : ");
    char[] second = null;
    try {
      second = ask("Encore une fois : ");
      if (!Arrays.equals(first, second)) {
        throw refusal("Les deux saisies diffèrent : " + nothingDone);
      }
      return new Password(first);
    } catch (IllegalArgumentException refused) {
      throw refusal(refused.getMessage());
    } finally {
      erase(first);
      erase(second);
    }
  }

  private char[] ask(String label) {
    return prompt.read(label)
        .orElseThrow(() -> refusal("Aucun mot de passe saisi : lancez cette commande dans un terminal."));
  }

  private ParameterException refusal(String message) {
    return new ParameterException(spec.commandLine(), message);
  }

  private static void erase(char[] secret) {
    if (secret != null) {
      Arrays.fill(secret, '\0');
    }
  }
}
