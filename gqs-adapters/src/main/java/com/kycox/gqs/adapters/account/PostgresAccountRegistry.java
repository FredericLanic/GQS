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
import com.kycox.gqs.core.AccountException;
import com.kycox.gqs.core.AccountRegistry;
import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.Username;
import com.kycox.gqs.core.UsernameTakenException;
import com.kycox.gqs.core.login.AccountLookup;
import com.kycox.gqs.core.login.StoredAccount;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.util.Optional;

/** Les comptes, dans la base de GQS. */
public final class PostgresAccountRegistry implements AccountRegistry, AccountLookup {

  /** Sans ligne créée, le nom est pris : la base le décide, sans lecture préalable. */
  private static final String INSERT_ACCOUNT = """
      INSERT INTO account (username, password_hash, role, created_at) VALUES (?, ?, ?, ?)
      ON CONFLICT (username) DO NOTHING
      RETURNING id""";

  private static final String FIND_ACCOUNT = "SELECT id, password_hash, role FROM account WHERE username = ?";

  private final GqsDatabase database;
  private final Clock clock = Clock.systemUTC();

  public PostgresAccountRegistry(DatabaseSettings settings) {
    this.database = AccountDatabase.of(settings);
  }

  @Override
  public long register(Username username, String passwordHash, AccountRole role) {
    return database.inTransaction(connection -> insert(connection, username, passwordHash, role));
  }

  @Override
  public Optional<StoredAccount> find(Username username) {
    return database.reading(connection -> {
      try (PreparedStatement query = connection.prepareStatement(FIND_ACCOUNT)) {
        query.setString(1, username.value());
        try (ResultSet found = query.executeQuery()) {
          return found.next()
              ? Optional.of(new StoredAccount(found.getLong(1), username, found.getString(2),
                  AccountRole.valueOf(found.getString(3))))
              : Optional.empty();
        }
      }
    });
  }

  private long insert(Connection connection, Username username, String passwordHash, AccountRole role)
      throws SQLException {
    try (PreparedStatement insertion = connection.prepareStatement(INSERT_ACCOUNT)) {
      insertion.setString(1, username.value());
      insertion.setString(2, passwordHash);
      insertion.setString(3, role.name());
      insertion.setString(4, clock.instant().toString());
      try (ResultSet created = insertion.executeQuery()) {
        if (!created.next()) {
          throw new UsernameTakenException(username);
        }
        return created.getLong(1);
      }
    }
  }
}
