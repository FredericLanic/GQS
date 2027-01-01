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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.adapters.database.DatabaseSettings;
import com.kycox.gqs.adapters.queue.TestDatabase;
import com.kycox.gqs.core.AccountException;
import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.Username;
import com.kycox.gqs.core.UsernameTakenException;
import com.kycox.gqs.core.login.StoredAccount;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PostgresAccountRegistryTest {

  @TempDir
  private Path folder;

  private TestDatabase database;
  private PostgresAccountRegistry accounts;

  @BeforeEach
  void emptyTheDatabase() {
    database = TestDatabase.emptied();
    accounts = new PostgresAccountRegistry(database.settings(folder));
  }

  @Test
  void keepsTheNameTheHashAndTheRole() throws SQLException {
    accounts.register(new Username("Admin"), "empreinte-1", AccountRole.ADMIN);
    accounts.register(new Username("alice"), "empreinte-2", AccountRole.USER);

    assertThat(rows()).containsExactly("admin empreinte-1 ADMIN", "alice empreinte-2 USER");
  }

  @Test
  void refusesANameAlreadyTaken() throws SQLException {
    accounts.register(new Username("alice"), "empreinte-1", AccountRole.USER);

    assertThatThrownBy(() -> accounts.register(new Username("ALICE"), "empreinte-2", AccountRole.ADMIN))
        .isInstanceOf(UsernameTakenException.class)
        .hasMessage("Ce nom de compte est déjà pris : alice");
    assertThat(rows()).containsExactly("alice empreinte-1 USER");
  }

  @Test
  void givesANameToOnlyOneOfTwoSimultaneousRegistrations() throws Exception {
    Callable<Boolean> registration = () -> {
      try {
        accounts.register(new Username("alice"), "empreinte", AccountRole.USER);
        return true;
      } catch (UsernameTakenException _) {
        return false;
      }
    };

    try (var threads = Executors.newFixedThreadPool(2)) {
      List<Future<Boolean>> answers = threads.invokeAll(List.of(registration, registration));
      assertThat(List.of(answers.get(0).get(), answers.get(1).get())).containsExactlyInAnyOrder(true, false);
    }
    assertThat(rows()).containsExactly("alice empreinte USER");
  }

  @Test
  void findsAnAccountByItsName() {
    long id = accounts.register(new Username("alice"), "empreinte", AccountRole.ADMIN);

    assertThat(accounts.find(new Username("ALICE")))
        .contains(new StoredAccount(id, new Username("alice"), "empreinte", AccountRole.ADMIN, false, 1));
    assertThat(accounts.find(new Username("bob"))).isEmpty();
  }

  @Test
  void releasesOnlyTheOldUsersThatNeverActivatedTheirTotp() throws SQLException {
    long old = accounts.register(new Username("ancien"), "empreinte", AccountRole.USER);
    // Comme après une inscription abandonnée : un TOTP en attente, supprimé avec le compte.
    update("INSERT INTO totp (account_id, secret) VALUES (" + old + ", decode('00', 'hex'))");
    long unmarked = accounts.register(new Username("sans-marque"), "empreinte", AccountRole.USER);
    update("INSERT INTO totp (account_id, secret, active, last_step) VALUES (" + unmarked
        + ", decode('00', 'hex'), TRUE, 1)");
    long asking = accounts.register(new Username("demandeur"), "empreinte", AccountRole.USER);
    update("INSERT INTO queued_project (owner, name, ref, account_id, status, added_at) VALUES ('o', 'n', 'r', "
        + asking + ", 'WAITING', '2027-01-01T10:00:00Z')");
    long removed = accounts.register(new Username("retireur"), "empreinte", AccountRole.USER);
    update("INSERT INTO removed_request (account_id, added_at) VALUES (" + removed + ", '2027-01-01T10:00:00Z')");
    accounts.register(new Username("admin"), "empreinte", AccountRole.ADMIN);
    long active = accounts.register(new Username("actif"), "empreinte", AccountRole.USER);
    long disabled = accounts.register(new Username("ferme"), "empreinte", AccountRole.USER);
    update("UPDATE account SET activated_at = created_at WHERE id = " + active);
    update("UPDATE account SET disabled_at = created_at WHERE id = " + disabled);

    accounts.removeNeverActivated(Instant.now().minus(Duration.ofHours(24)));
    assertThat(rows()).hasSize(7);
    accounts.removeNeverActivated(Instant.now().plus(Duration.ofMinutes(1)));

    assertThat(rows()).containsExactly("sans-marque empreinte USER", "demandeur empreinte USER",
        "retireur empreinte USER", "admin empreinte ADMIN", "actif empreinte USER", "ferme empreinte USER");
  }

  @Test
  void givesNoSessionVersionToADisabledOrUnknownAccount() {
    long id = accounts.register(new Username("alice"), "empreinte", AccountRole.USER);
    PostgresAccountAdministration administration =
        new PostgresAccountAdministration(database.settings(folder));
    assertThat(accounts.sessionVersion(id)).hasValue(1);

    administration.disable(id);
    assertThat(accounts.sessionVersion(id)).isEmpty();
    administration.enable(id);

    assertThat(accounts.sessionVersion(id)).hasValue(2);
    assertThat(accounts.sessionVersion(id + 1)).isEmpty();
  }

  @Test
  void changesThePasswordAndTheSessionVersionOfAnEnabledAccountOnly() {
    long id = accounts.register(new Username("alice"), "ancienne", AccountRole.USER);

    assertThat(accounts.changePassword(id, 1, "nouvelle")).hasValue(2);
    // Une demande partie avant ce changement ne l'écrase pas.
    assertThat(accounts.changePassword(id, 1, "ancienne")).isEmpty();
    assertThat(accounts.find(new Username("alice")).orElseThrow().passwordHash()).isEqualTo("nouvelle");

    new PostgresAccountAdministration(database.settings(folder)).disable(id);
    assertThat(accounts.changePassword(id, 3, "autre")).isEmpty();
  }

  @Test
  void resetsAnAccountToItsFirstSignIn() throws SQLException {
    long id = accounts.register(new Username("alice"), "ancienne", AccountRole.ADMIN);
    update("INSERT INTO totp (account_id, secret, active, last_step) VALUES (" + id
        + ", decode('00', 'hex'), TRUE, 1)");
    update("INSERT INTO recovery_code (account_id, code_hash) VALUES (" + id + ", 'a')");
    update("INSERT INTO totp_replacement (account_id, secret) VALUES (" + id + ", decode('00', 'hex'))");

    assertThat(accounts.reset(new Username("alice"), "nouvelle")).isTrue();
    assertThat(accounts.reset(new Username("bob"), "nouvelle")).isFalse();

    assertThat(accounts.sessionVersion(id)).hasValue(2);
    assertThat(accounts.find(new Username("alice")).orElseThrow().passwordHash()).isEqualTo("nouvelle");
    assertThat(count("totp WHERE active OR version <> 2")).isZero();
    assertThat(count("recovery_code")).isZero();
    assertThat(count("totp_replacement")).isZero();

    // Le dernier administrateur actif ne se désactive pas.
    accounts.register(new Username("autre"), "empreinte", AccountRole.ADMIN);
    new PostgresAccountAdministration(database.settings(folder)).disable(id);
    accounts.reset(new Username("alice"), "encore");
    assertThat(accounts.find(new Username("alice")).orElseThrow().disabled()).isTrue();
  }

  @Test
  void reportsAMissingDatabasePassword() {
    PostgresAccountRegistry unreachable = new PostgresAccountRegistry(
        new DatabaseSettings(database.url(), "gqs", folder.resolve("absent")));

    assertThatThrownBy(() -> unreachable.register(new Username("alice"), "empreinte", AccountRole.USER))
        .isInstanceOf(AccountException.class)
        .hasMessageStartingWith("Comptes impossibles à lire ou à écrire : mot de passe de la base absent");
  }

  private void update(String sql) throws SQLException {
    try (Connection connection = database.connect(); Statement statement = connection.createStatement()) {
      statement.executeUpdate(sql);
    }
  }

  private long count(String from) throws SQLException {
    try (Connection connection = database.connect();
        Statement query = connection.createStatement();
        ResultSet found = query.executeQuery("SELECT count(*) FROM " + from)) {
      found.next();
      return found.getLong(1);
    }
  }

  private List<String> rows() throws SQLException {
    try (Connection connection = database.connect();
        Statement query = connection.createStatement();
        ResultSet found = query.executeQuery("SELECT username, password_hash, role FROM account ORDER BY id")) {
      List<String> rows = new ArrayList<>();
      while (found.next()) {
        rows.add(found.getString(1) + " " + found.getString(2) + " " + found.getString(3));
      }
      return rows;
    }
  }
}
