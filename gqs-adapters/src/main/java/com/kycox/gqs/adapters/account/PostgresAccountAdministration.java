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

import com.kycox.gqs.adapters.database.DatabaseSettings;
import com.kycox.gqs.adapters.database.GqsDatabase;
import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.Username;
import com.kycox.gqs.core.login.AccountAdministration;
import com.kycox.gqs.core.login.ListedAccount;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** La désactivation des comptes, dans la base de GQS. */
public final class PostgresAccountAdministration implements AccountAdministration {

  private static final String LIST_ACCOUNTS = """
      SELECT id, username, role, created_at, activated_at IS NOT NULL, disabled_at IS NOT NULL
      FROM account ORDER BY username""";
  private static final String EXISTS = "SELECT 1 FROM account WHERE id = ?";
  private static final String IS_LAST_ADMINISTRATOR = """
      SELECT 1 FROM account
      WHERE id = ? AND role = 'ADMIN' AND disabled_at IS NULL
        AND NOT EXISTS (SELECT 1 FROM account other
                        WHERE other.role = 'ADMIN' AND other.disabled_at IS NULL AND other.id <> account.id)""";
  private static final String DISABLE = """
      UPDATE account SET disabled_at = ?, session_version = session_version + 1
      WHERE id = ? AND disabled_at IS NULL""";
  private static final String ENABLE = "UPDATE account SET disabled_at = NULL WHERE id = ?";

  private final GqsDatabase database;
  private final Clock clock = Clock.systemUTC();

  public PostgresAccountAdministration(DatabaseSettings settings) {
    this.database = AccountDatabase.of(settings);
  }

  @Override
  public List<ListedAccount> list() {
    return database.reading(connection -> {
      try (PreparedStatement query = connection.prepareStatement(LIST_ACCOUNTS);
          ResultSet found = query.executeQuery()) {
        List<ListedAccount> accounts = new ArrayList<>();
        while (found.next()) {
          accounts.add(new ListedAccount(found.getLong(1), new Username(found.getString(2)),
              AccountRole.valueOf(found.getString(3)), Instant.parse(found.getString(4)), found.getBoolean(5),
              found.getBoolean(6)));
        }
        return accounts;
      }
    });
  }

  /** Vérification et écriture d'un seul tenant : deux administrateurs ne peuvent pas se désactiver l'un l'autre. */
  @Override
  public Outcome disable(long accountId) {
    return database.inTransaction(connection -> {
      if (!matches(connection, EXISTS, accountId)) {
        return Outcome.UNKNOWN;
      }
      if (matches(connection, IS_LAST_ADMINISTRATOR, accountId)) {
        return Outcome.LAST_ADMINISTRATOR;
      }
      try (PreparedStatement update = connection.prepareStatement(DISABLE)) {
        update.setString(1, clock.instant().toString());
        update.setLong(2, accountId);
        update.executeUpdate();
      }
      return Outcome.DONE;
    });
  }

  @Override
  public Outcome enable(long accountId) {
    return database.inTransaction(connection -> {
      try (PreparedStatement update = connection.prepareStatement(ENABLE)) {
        update.setLong(1, accountId);
        return update.executeUpdate() == 1 ? Outcome.DONE : Outcome.UNKNOWN;
      }
    });
  }

  private static boolean matches(Connection connection, String sql, long accountId) throws SQLException {
    try (PreparedStatement query = connection.prepareStatement(sql)) {
      query.setLong(1, accountId);
      try (ResultSet found = query.executeQuery()) {
        return found.next();
      }
    }
  }
}
