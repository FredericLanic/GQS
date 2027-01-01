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
import com.kycox.gqs.core.login.AttemptStore;
import com.kycox.gqs.core.login.Attempts;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import java.util.function.Function;

/**
 * Les compteurs d'essais, dans la base de GQS : un redémarrage ne les efface pas. Le verrou des écritures empêche deux
 * essais simultanés de lire le même compteur.
 */
public final class PostgresAttemptStore implements AttemptStore {

  private static final String FIND = "SELECT attempts, last_at, blocked_until FROM login_attempt WHERE name = ?";
  private static final String SAVE = """
      INSERT INTO login_attempt (name, attempts, last_at, blocked_until) VALUES (?, ?, ?, ?)
      ON CONFLICT (name) DO UPDATE
      SET attempts = EXCLUDED.attempts, last_at = EXCLUDED.last_at, blocked_until = EXCLUDED.blocked_until""";

  private final GqsDatabase database;

  public PostgresAttemptStore(DatabaseSettings settings) {
    this.database = AccountDatabase.of(settings);
  }

  @Override
  public Optional<Attempts> update(String key, Function<Optional<Attempts>, Attempts> change) {
    return database.inTransaction(connection -> {
      Optional<Attempts> before = find(connection, key);
      Attempts after = change.apply(before);
      // Un essai refusé ne change rien : rien à écrire.
      if (!before.equals(Optional.of(after))) {
        save(connection, key, after);
      }
      return before;
    });
  }

  @Override
  public void forget(String key) {
    database.inTransaction(connection -> {
      try (PreparedStatement deletion = connection.prepareStatement("DELETE FROM login_attempt WHERE name = ?")) {
        deletion.setString(1, key);
        return deletion.executeUpdate();
      }
    });
  }

  @Override
  public void forgetAll() {
    database.inTransaction(connection -> {
      try (PreparedStatement deletion = connection.prepareStatement("DELETE FROM login_attempt")) {
        return deletion.executeUpdate();
      }
    });
  }

  @Override
  public void forgetOlderThan(Instant instant) {
    database.inTransaction(connection -> {
      try (PreparedStatement deletion = connection.prepareStatement("DELETE FROM login_attempt WHERE last_at < ?")) {
        deletion.setLong(1, instant.toEpochMilli());
        return deletion.executeUpdate();
      }
    });
  }

  private static Optional<Attempts> find(Connection connection, String key) throws SQLException {
    try (PreparedStatement query = connection.prepareStatement(FIND)) {
      query.setString(1, key);
      try (ResultSet found = query.executeQuery()) {
        return found.next()
            ? Optional.of(new Attempts(found.getInt(1), Instant.ofEpochMilli(found.getLong(2)),
                Instant.ofEpochMilli(found.getLong(3))))
            : Optional.empty();
      }
    }
  }

  private static void save(Connection connection, String key, Attempts attempts) throws SQLException {
    try (PreparedStatement saving = connection.prepareStatement(SAVE)) {
      saving.setString(1, key);
      saving.setInt(2, attempts.count());
      saving.setLong(3, attempts.last().toEpochMilli());
      saving.setLong(4, attempts.blockedUntil().toEpochMilli());
      saving.executeUpdate();
    }
  }
}
