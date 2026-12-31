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

import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.Password;
import com.kycox.gqs.core.Username;
import java.util.Arrays;
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/** {@code gqs create-admin <nom>} : crée un compte qui voit tout. Seule la ligne de commande le peut. */
@Command(name = "create-admin",
    description = "Crée un compte administrateur ; le mot de passe est demandé sans être affiché.")
final class CreateAdminCommand implements Callable<Integer> {

  private final Accounts accounts;

  @Parameters(paramLabel = "<nom>", description = "Le nom du compte : a-z, 0-9, « . », « _ », « - ».")
  private Username username;

  @Spec
  private CommandSpec spec;

  CreateAdminCommand(Accounts accounts) {
    this.accounts = accounts;
  }

  @Override
  public Integer call() {
    try (Password password = askTwice()) {
      accounts.creation().create(username, password, AccountRole.ADMIN);
    }
    spec.commandLine().getOut().println("Compte administrateur créé : " + username);
    return CommandLine.ExitCode.OK;
  }

  private Password askTwice() {
    char[] first = ask("Mot de passe : ");
    char[] second = null;
    try {
      second = ask("Encore une fois : ");
      if (!Arrays.equals(first, second)) {
        throw refusal("Les deux saisies diffèrent : aucun compte créé.");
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
    return accounts.prompt().read(label)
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
