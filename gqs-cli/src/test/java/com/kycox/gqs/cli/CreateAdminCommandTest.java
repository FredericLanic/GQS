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

import com.kycox.gqs.core.AccountRegistry;
import com.kycox.gqs.core.CreateAccount;
import com.kycox.gqs.core.UsernameTakenException;
import com.kycox.gqs.core.analysis.SecurityScanners;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

class CreateAdminCommandTest {

  private static final String SECRET = "un mot de passe";

  private final StringWriter out = new StringWriter();
  private final StringWriter err = new StringWriter();
  private final List<String> registered = new ArrayList<>();
  private final Deque<char[]> typed = new ArrayDeque<>();

  private final AccountRegistry registry = (username, hash, role) -> {
    registered.add(username + " " + hash + " " + role);
    return 1;
  };

  private int run(AccountRegistry accounts, String name, String... passwords) {
    for (String password : passwords) {
      typed.add(password.toCharArray());
    }
    CreateAccount creation = new CreateAccount(password -> "empreinte", accounts);
    CommandLine command = GqsCommand.commandLine(new Adapters(null, null, null, null, null, new SecurityScanners(null, null, null), null, null,
        null, null, null, null, null, new Accounts(creation, label -> Optional.ofNullable(typed.poll()), null, null)));
    command.setOut(new PrintWriter(out, true)).setErr(new PrintWriter(err, true));
    return command.execute("create-admin", name);
  }

  @Test
  void createsAnAdministrator() {
    int exitCode = run(registry, "Admin", SECRET, SECRET);

    assertThat(exitCode).isZero();
    assertThat(registered).containsExactly("admin empreinte ADMIN");
    assertThat(out.toString()).contains("Compte administrateur créé : admin").doesNotContain(SECRET);
  }

  @Test
  void refusesTwoDifferentPasswords() {
    int exitCode = run(registry, "admin", SECRET, "un autre mot de passe");

    assertThat(exitCode).isEqualTo(CommandLine.ExitCode.USAGE);
    assertThat(err.toString()).contains("Les deux saisies diffèrent").doesNotContain(SECRET);
    assertThat(registered).isEmpty();
  }

  @Test
  void refusesAPasswordTooShort() {
    int exitCode = run(registry, "admin", "court", "court");

    assertThat(exitCode).isEqualTo(CommandLine.ExitCode.USAGE);
    assertThat(err.toString()).contains("Mot de passe refusé").doesNotContain("court");
    assertThat(registered).isEmpty();
  }

  @Test
  void refusesToRunWithoutATerminal() {
    int exitCode = run(registry, "admin");

    assertThat(exitCode).isEqualTo(CommandLine.ExitCode.USAGE);
    assertThat(err.toString()).contains("lancez cette commande dans un terminal");
    assertThat(registered).isEmpty();
  }

  @Test
  void refusesAWrongNameBeforeAskingForThePassword() {
    int exitCode = run(registry, "refusé ici", SECRET, SECRET);

    assertThat(exitCode).isEqualTo(CommandLine.ExitCode.USAGE);
    assertThat(err.toString()).contains("Nom de compte refusé").doesNotContain("refusé ici");
    assertThat(typed).hasSize(2);
  }

  @Test
  void saysThatTheNameIsTaken() {
    int exitCode = run((username, hash, role) -> {
      throw new UsernameTakenException(username);
    }, "admin", SECRET, SECRET);

    assertThat(exitCode).isEqualTo(CommandLine.ExitCode.SOFTWARE);
    assertThat(err.toString()).isEqualToIgnoringNewLines("Ce nom de compte est déjà pris : admin");
  }
}
