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

import com.kycox.gqs.core.analysis.SecurityScanners;
import com.kycox.gqs.core.login.AttemptStore;
import com.kycox.gqs.core.login.Attempts;
import com.kycox.gqs.core.login.LoginThrottle;
import com.kycox.gqs.core.login.ResetAccount;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

class ResetAccountCommandTest {

  private static final String SECRET = "un mot de passe";

  private final StringWriter out = new StringWriter();
  private final StringWriter err = new StringWriter();
  private final List<String> reset = new ArrayList<>();
  private final Deque<char[]> typed = new ArrayDeque<>();

  @Test
  void resetsTheAccountWithANewPassword() {
    assertThat(run("Alice", SECRET, SECRET)).isZero();

    assertThat(reset).containsExactly("alice empreinte");
    assertThat(out.toString()).contains("Compte remis à la première connexion : alice").doesNotContain(SECRET);
  }

  @Test
  void saysThatTheAccountIsUnknown() {
    assertThat(run("bob", SECRET, SECRET)).isEqualTo(CommandLine.ExitCode.SOFTWARE);

    assertThat(err.toString()).contains("Aucun compte de ce nom : bob");
  }

  @Test
  void changesNothingForTwoDifferentPasswords() {
    assertThat(run("alice", SECRET, "un autre mot de passe")).isEqualTo(CommandLine.ExitCode.USAGE);

    assertThat(err.toString()).contains("Les deux saisies diffèrent : rien n'est changé.").doesNotContain(SECRET);
    assertThat(reset).isEmpty();
  }

  private int run(String name, String... passwords) {
    for (String password : passwords) {
      typed.add(password.toCharArray());
    }
    ResetAccount recovery = new ResetAccount(password -> "empreinte", (username, hash) -> {
      boolean known = username.value().equals("alice");
      if (known) {
        reset.add(username.value() + " " + hash);
      }
      return known;
    }, new LoginThrottle(new ForgettingStore(), Clock.systemUTC()));
    Accounts accounts = new Accounts(null, label -> Optional.ofNullable(typed.poll()), null, recovery);
    CommandLine command = GqsCommand.commandLine(
        new Adapters(null, null, null, null, null, new SecurityScanners(null, null, null), null, null,
            null, null, null, null, null, accounts));
    command.setOut(new PrintWriter(out, true)).setErr(new PrintWriter(err, true));
    return command.execute("reset-account", name);
  }

  /** Seul l'oubli des essais d'un nom est attendu. */
  private static final class ForgettingStore implements AttemptStore {

    @Override
    public void forget(String key) {
      // Rien n'est compté dans cet essai.
    }

    @Override
    public void forgetAll() {
      throw new UnsupportedOperationException();
    }

    @Override
    public Optional<Attempts> update(String key, Function<Optional<Attempts>, Attempts> change) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void forgetOlderThan(Instant instant) {
      throw new UnsupportedOperationException();
    }
  }
}
