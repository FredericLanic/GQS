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
import com.kycox.gqs.core.login.AbandonedAccounts;
import com.kycox.gqs.core.login.AccountAccess;
import com.kycox.gqs.core.login.AccountCredentials;
import com.kycox.gqs.core.login.AccountLookup;
import com.kycox.gqs.core.login.AccountRecovery;
import com.kycox.gqs.core.login.StoredAccount;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

/** Les comptes, dans la base de GQS. */
public final class PostgresAccountRegistry implements AccountRegistry, AccountLookup, AccountAccess,
    AbandonedAccounts, AccountCredentials, AccountRecovery {

  /** Sans ligne créée, le nom est pris : la base le décide, sans lecture préalable. */
  private static final String INSERT_ACCOUNT = """
      INSERT INTO account (username, password_hash, role, created_at) VALUES (?, ?, ?, ?)
      ON CONFLICT (username) DO NOTHING
      RETURNING id""";

  private static final String FIND_ACCOUNT =
      "SELECT id, password_hash, role, disabled_at IS NOT NULL, session_version FROM account WHERE username = ?";
  private static final String FIND_SESSION_VERSION =
      "SELECT session_version FROM account WHERE id = ? AND disabled_at IS NULL";
  /**
   * {@code created_at} se compare à la seconde : {@link GqsDatabase#toTheSecond}. Un compte jamais activé n'a pas de
   * demandes ; le vérifier évite qu'une ligne inattendue bloque les inscriptions. Un TOTP actif le protège aussi, même
   * activé par un site d'avant {@code activated_at} resté lancé.
   */
  private static final String DELETE_NEVER_ACTIVATED = """
      DELETE FROM account
      WHERE role = 'USER' AND activated_at IS NULL AND disabled_at IS NULL AND left(created_at, 19) COLLATE "C" < ?
        AND NOT EXISTS (SELECT 1 FROM totp WHERE account_id = account.id AND active)
        AND NOT EXISTS (SELECT 1 FROM queued_project WHERE account_id = account.id)
        AND NOT EXISTS (SELECT 1 FROM removed_request WHERE account_id = account.id)""";

  private static final String CHANGE_PASSWORD = """
      UPDATE account SET password_hash = ?, session_version = session_version + 1
      WHERE id = ? AND disabled_at IS NULL AND session_version = ?
      RETURNING session_version""";
  private static final String RESET_PASSWORD = """
      UPDATE account SET password_hash = ?, session_version = session_version + 1
      WHERE username = ?
      RETURNING id""";
  /** La ligne reste, pour que la version du secret ne reparte pas de 1 : un nouveau TOTP la remplacera. */
  private static final List<String> FORGET_SECOND_FACTOR = List.of(
      "DELETE FROM recovery_code WHERE account_id = ?",
      "DELETE FROM totp_replacement WHERE account_id = ?",
      "UPDATE totp SET active = FALSE, version = version + 1, last_step = NULL WHERE account_id = ?");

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
                  AccountRole.valueOf(found.getString(3)), found.getBoolean(4), found.getLong(5)))
              : Optional.empty();
        }
      }
    });
  }

  @Override
  public OptionalLong sessionVersion(long accountId) {
    return database.reading(connection -> {
      try (PreparedStatement query = connection.prepareStatement(FIND_SESSION_VERSION)) {
        query.setLong(1, accountId);
        try (ResultSet found = query.executeQuery()) {
          return found.next() ? OptionalLong.of(found.getLong(1)) : OptionalLong.empty();
        }
      }
    });
  }

  @Override
  public void removeNeverActivated(Instant createdBefore) {
    database.inTransaction(connection -> {
      try (PreparedStatement deletion = connection.prepareStatement(DELETE_NEVER_ACTIVATED)) {
        deletion.setString(1, GqsDatabase.toTheSecond(createdBefore));
        return deletion.executeUpdate();
      }
    });
  }

  @Override
  public OptionalLong changePassword(long accountId, long expectedVersion, String passwordHash) {
    return database.inTransaction(connection -> {
      try (PreparedStatement update = connection.prepareStatement(CHANGE_PASSWORD)) {
        update.setString(1, passwordHash);
        update.setLong(2, accountId);
        update.setLong(3, expectedVersion);
        try (ResultSet changed = update.executeQuery()) {
          return changed.next() ? OptionalLong.of(changed.getLong(1)) : OptionalLong.empty();
        }
      }
    });
  }

  @Override
  public boolean reset(Username username, String passwordHash) {
    return database.inTransaction(connection -> {
      long accountId;
      try (PreparedStatement update = connection.prepareStatement(RESET_PASSWORD)) {
        update.setString(1, passwordHash);
        update.setString(2, username.value());
        try (ResultSet changed = update.executeQuery()) {
          if (!changed.next()) {
            return false;
          }
          accountId = changed.getLong(1);
        }
      }
      for (String forgetting : FORGET_SECOND_FACTOR) {
        try (PreparedStatement statement = connection.prepareStatement(forgetting)) {
          statement.setLong(1, accountId);
          statement.executeUpdate();
        }
      }
      return true;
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
