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

import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Spec;

/**
 * {@code gqs reset-login-attempts} : remet à zéro les limites d'essais de connexion (D77) et d'inscription (D82), quand des essais répétés
 * retardent le titulaire d'un compte ou les nouveaux venus.
 */
@Command(name = "reset-login-attempts", description = "Remet à zéro les limites d'essais de connexion et d'inscription au site.")
final class ResetLoginAttemptsCommand implements Callable<Integer> {

  private final Accounts accounts;

  @Spec
  private CommandSpec spec;

  ResetLoginAttemptsCommand(Accounts accounts) {
    this.accounts = accounts;
  }

  @Override
  public Integer call() {
    accounts.throttle().forgetAll();
    spec.commandLine().getOut().println("Compteurs d'essais remis à zéro.");
    return CommandLine.ExitCode.OK;
  }
}
