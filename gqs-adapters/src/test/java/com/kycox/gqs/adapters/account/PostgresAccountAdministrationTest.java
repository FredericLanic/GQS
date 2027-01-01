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
package com.kycox.gqs.adapters.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.kycox.gqs.adapters.queue.TestDatabase;
import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.Username;
import com.kycox.gqs.core.login.AccountAdministration.Outcome;
import com.kycox.gqs.core.login.ListedAccount;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PostgresAccountAdministrationTest {

  @TempDir
  private Path folder;

  private TestDatabase database;
  private PostgresAccountRegistry accounts;
  private PostgresAccountAdministration administration;

  @BeforeEach
  void emptyTheDatabase() {
    database = TestDatabase.emptied();
    accounts = new PostgresAccountRegistry(database.settings(folder));
    administration = new PostgresAccountAdministration(database.settings(folder));
  }

  @Test
  void listsTheAccountsByNameWithTheirState() {
    long zoe = register("zoe", AccountRole.USER);
    register("admin", AccountRole.ADMIN);

    assertThat(administration.disable(zoe)).isEqualTo(Outcome.DONE);

    assertThat(administration.list())
        .extracting(account -> account.username().value(), ListedAccount::role, ListedAccount::activated,
            ListedAccount::disabled)
        .containsExactly(
            tuple("admin", AccountRole.ADMIN, false, false),
            tuple("zoe", AccountRole.USER, false, true));
  }

  @Test
  void keepsTheLastActiveAdministrator() {
    long first = register("premier", AccountRole.ADMIN);
    long second = register("second", AccountRole.ADMIN);

    assertThat(administration.disable(first)).isEqualTo(Outcome.DONE);
    assertThat(administration.disable(second)).isEqualTo(Outcome.LAST_ADMINISTRATOR);
    // Désactiver de nouveau un compte déjà désactivé ne change rien.
    assertThat(administration.disable(first)).isEqualTo(Outcome.DONE);
    assertThat(administration.enable(first)).isEqualTo(Outcome.DONE);
    assertThat(administration.disable(second)).isEqualTo(Outcome.DONE);
  }

  @Test
  void saysThatAnAccountIsUnknown() {
    assertThat(administration.disable(42)).isEqualTo(Outcome.UNKNOWN);
    assertThat(administration.enable(42)).isEqualTo(Outcome.UNKNOWN);
  }

  /** La migration V7 reconnaît les comptes qui avaient déjà activé leur TOTP. */
  @Test
  void remembersTheAccountsActivatedBeforeThisVersion() throws SQLException {
    TestDatabase old = TestDatabase.emptied();
    old.migrateUpTo("6");
    try (Connection connection = old.connect(); Statement statement = connection.createStatement()) {
      statement.executeUpdate("""
          INSERT INTO account (username, password_hash, role, created_at)
          VALUES ('actif', 'e', 'USER', '2027-01-01T10:00:00Z'), ('jamais', 'e', 'USER', '2027-01-01T10:00:00Z')""");
      statement.executeUpdate("""
          INSERT INTO totp (account_id, secret, active, last_step)
          SELECT id, decode('00', 'hex'), TRUE, 1 FROM account WHERE username = 'actif'""");
    }

    assertThat(new PostgresAccountAdministration(old.settings(folder)).list())
        .extracting(ListedAccount::activated)
        .containsExactly(true, false);
  }

  private long register(String name, AccountRole role) {
    return accounts.register(new Username(name), "empreinte", role);
  }
}
