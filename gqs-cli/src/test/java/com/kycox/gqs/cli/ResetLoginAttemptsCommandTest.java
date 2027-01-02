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

import com.kycox.gqs.core.AccountException;
import com.kycox.gqs.core.analysis.SecurityScanners;
import com.kycox.gqs.core.login.AttemptStore;
import com.kycox.gqs.core.login.Attempts;
import com.kycox.gqs.core.login.LoginThrottle;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

class ResetLoginAttemptsCommandTest {

  private final StringWriter out = new StringWriter();
  private final StringWriter err = new StringWriter();

  @Test
  void forgetsEveryCounter() {
    CountingStore store = new CountingStore(null);

    assertThat(run(store)).isZero();
    assertThat(store.resets).isEqualTo(1);
    assertThat(out.toString()).contains("Compteurs d'essais remis à zéro.");
  }

  @Test
  void saysThatTheDatabaseIsUnreachable() {
    assertThat(run(new CountingStore(new AccountException("Base injoignable"))))
        .isEqualTo(CommandLine.ExitCode.SOFTWARE);
    assertThat(err.toString()).isEqualToIgnoringNewLines("Base injoignable");
  }

  private int run(AttemptStore store) {
    Accounts accounts = new Accounts(null, null, new LoginThrottle(store, Clock.systemUTC()), null);
    CommandLine command = GqsCommand.commandLine(
        new Adapters(null, null, null, null, null, new SecurityScanners(null, null, null), null, null,
            null, null, null, null, null, accounts));
    command.setOut(new PrintWriter(out, true)).setErr(new PrintWriter(err, true));
    return command.execute("reset-login-attempts");
  }

  /** Seule la remise à zéro est attendue de la commande. */
  private static final class CountingStore implements AttemptStore {

    private final AccountException failure;
    private int resets;

    private CountingStore(AccountException failure) {
      this.failure = failure;
    }

    @Override
    public void forgetAll() {
      if (failure != null) {
        throw failure;
      }
      resets++;
    }

    @Override
    public Optional<Attempts> update(String key, Function<Optional<Attempts>, Attempts> change) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void forget(String key) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void forgetOlderThan(Instant instant) {
      throw new UnsupportedOperationException();
    }
  }
}
