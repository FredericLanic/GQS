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
package com.kycox.gqs.adapters.queue;

import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.ProjectQueue;
import com.kycox.gqs.core.QueueAddition;
import com.kycox.gqs.core.QueueException;
import com.kycox.gqs.core.RepositoryUrl;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.util.OptionalLong;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

/**
 * La file d'attente dans un fichier SQLite, dont Flyway tient le schéma à jour. Le fichier n'est créé qu'au premier
 * usage : les autres commandes de GQS n'en ont pas besoin.
 */
public final class SqliteProjectQueue implements ProjectQueue {

  /** Le temps laissé à une autre commande GQS pour finir d'écrire. */
  private static final int BUSY_TIMEOUT_MILLIS = 10_000;
  private static final String MIGRATIONS = "classpath:com/kycox/gqs/adapters/queue/migration";

  private static final String FIND_WAITING = """
      SELECT id FROM queued_project
      WHERE status = 'WAITING' AND lower(owner) = lower(?) AND lower(name) = lower(?) AND ref = ?""";
  private static final String INSERT_WAITING = """
      INSERT INTO queued_project (owner, name, ref, status, added_at) VALUES (?, ?, ?, 'WAITING', ?)
      RETURNING id""";

  private final Path database;
  private final Clock clock;

  public SqliteProjectQueue(Path database) {
    this(database, Clock.systemUTC());
  }

  /** Pour les tests : l'heure est choisie. */
  SqliteProjectQueue(Path database, Clock clock) {
    this.database = database;
    this.clock = clock;
  }

  @Override
  public QueueAddition add(RepositoryUrl url, GitRef ref) {
    try (Connection connection = openMigratedDatabase().getConnection()) {
      // La transaction prend tout de suite le droit d'écrire : deux ajouts simultanés ne se croisent pas.
      connection.setAutoCommit(false);
      OptionalLong waiting = findWaiting(connection, url, ref);
      QueueAddition addition = waiting.isPresent()
          ? new QueueAddition(waiting.getAsLong(), true)
          : new QueueAddition(insert(connection, url, ref), false);
      connection.commit();
      return addition;
    } catch (IOException | SQLException | FlywayException e) {
      throw new QueueException("File d'attente impossible à lire ou à écrire : " + database + " (" + e.getMessage()
          + "). Réessayez ; si le fichier est abîmé, déplacez-le : une file neuve sera créée.", e);
    }
  }

  private SQLiteDataSource openMigratedDatabase() throws IOException, SQLException {
    Files.createDirectories(database.toAbsolutePath().getParent());
    SQLiteConfig config = new SQLiteConfig();
    config.setBusyTimeout(BUSY_TIMEOUT_MILLIS);
    config.setTransactionMode(SQLiteConfig.TransactionMode.IMMEDIATE);
    SQLiteDataSource source = new SQLiteDataSource(config);
    source.setUrl("jdbc:sqlite:" + database.toAbsolutePath());
    ensureReadable(source);
    Flyway.configure().dataSource(source).locations(MIGRATIONS).load().migrate();
    return source;
  }

  /**
   * Refuse un fichier qui n'est pas une base avant que Flyway ne l'ouvre : en échouant, Flyway le garde ouvert, et
   * Windows ne permet alors plus de le remplacer.
   */
  private static void ensureReadable(SQLiteDataSource source) throws SQLException {
    try (Connection connection = source.getConnection();
        Statement statement = connection.createStatement()) {
      statement.execute("PRAGMA schema_version");
    }
  }

  private static OptionalLong findWaiting(Connection connection, RepositoryUrl url, GitRef ref) throws SQLException {
    try (PreparedStatement query = connection.prepareStatement(FIND_WAITING)) {
      bindTarget(query, url, ref);
      try (ResultSet found = query.executeQuery()) {
        return found.next() ? OptionalLong.of(found.getLong(1)) : OptionalLong.empty();
      }
    }
  }

  private long insert(Connection connection, RepositoryUrl url, GitRef ref) throws SQLException {
    try (PreparedStatement insertion = connection.prepareStatement(INSERT_WAITING)) {
      bindTarget(insertion, url, ref);
      insertion.setString(4, clock.instant().toString());
      try (ResultSet created = insertion.executeQuery()) {
        created.next();
        return created.getLong(1);
      }
    }
  }

  private static void bindTarget(PreparedStatement statement, RepositoryUrl url, GitRef ref) throws SQLException {
    statement.setString(1, url.owner());
    statement.setString(2, url.name());
    statement.setString(3, ref.name());
  }
}
