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
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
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
    NewPassword entry = new NewPassword(accounts.prompt(), spec, "aucun compte créé.");
    try (Password password = entry.askTwice()) {
      accounts.creation().create(username, password, AccountRole.ADMIN);
    }
    spec.commandLine().getOut().println("Compte administrateur créé : " + username);
    return CommandLine.ExitCode.OK;
  }
}
