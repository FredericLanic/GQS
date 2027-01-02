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
import com.kycox.gqs.core.Username;
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/**
 * {@code gqs reset-account <nom>} : pour un téléphone et des codes de secours perdus. Nouveau mot de passe, puis un
 * nouveau TOTP à la connexion suivante. Seule la ligne de commande le peut.
 */
@Command(name = "reset-account",
    description = "Change le mot de passe d'un compte et retire son second facteur, à réactiver à la connexion.")
final class ResetAccountCommand implements Callable<Integer> {

  private final Accounts accounts;

  @Parameters(paramLabel = "<nom>", description = "Le nom du compte à dépanner.")
  private Username username;

  @Spec
  private CommandSpec spec;

  ResetAccountCommand(Accounts accounts) {
    this.accounts = accounts;
  }

  @Override
  public Integer call() {
    NewPassword entry = new NewPassword(accounts.prompt(), spec, "rien n'est changé.");
    try (Password password = entry.askTwice()) {
      if (!accounts.recovery().reset(username, password)) {
        spec.commandLine().getErr().println("Aucun compte de ce nom : " + username);
        return CommandLine.ExitCode.SOFTWARE;
      }
    }
    spec.commandLine().getOut().println("Compte remis à la première connexion : " + username);
    return CommandLine.ExitCode.OK;
  }
}
