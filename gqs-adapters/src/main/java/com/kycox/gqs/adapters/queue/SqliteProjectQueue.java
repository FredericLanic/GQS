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

import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.ProjectQueue;
import com.kycox.gqs.core.QueueAddition;
import com.kycox.gqs.core.QueueException;
import com.kycox.gqs.core.QueuedProject;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.Verdict;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.util.Optional;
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
  private static final String HAS_WAITING = "SELECT EXISTS (SELECT 1 FROM queued_project WHERE status = 'WAITING')";
  private static final String TAKE_NEXT = """
      UPDATE queued_project SET attempts = attempts + 1
      WHERE id = (SELECT id FROM queued_project WHERE status = 'WAITING' ORDER BY attempts, id LIMIT 1)
      RETURNING id, owner, name, ref""";
  private static final String RECORD_VERDICT = """
      UPDATE queued_project SET status = 'DONE', finished_at = ?, commit_sha = ?, verdict = ?, report = ?
      WHERE id = ? AND status = 'WAITING'""";
  private static final String RECORD_FAILURE = """
      UPDATE queued_project SET status = 'FAILED', finished_at = ?, failure = ?
      WHERE id = ? AND status = 'WAITING'""";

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
    return inTransaction(connection -> {
      OptionalLong waiting = findWaiting(connection, url, ref);
      return waiting.isPresent()
          ? new QueueAddition(waiting.getAsLong(), true)
          : new QueueAddition(insert(connection, url, ref), false);
    });
  }

  @Override
  public boolean hasWaiting() {
    return inTransaction(connection -> {
      try (Statement query = connection.createStatement();
          ResultSet found = query.executeQuery(HAS_WAITING)) {
        return found.next() && found.getBoolean(1);
      }
    });
  }

  @Override
  public Optional<QueuedProject> takeNext() {
    return inTransaction(connection -> {
      for (Optional<Row> row = takeRow(connection); row.isPresent(); row = takeRow(connection)) {
        try {
          return Optional.of(row.get().toProject());
        } catch (IllegalArgumentException refusal) {
          // Le fichier a été modifié hors de GQS : cette ligne ne doit ni être clonée, ni bloquer les autres.
          fail(connection, row.get().id(), "Demande illisible dans la file : " + refusal.getMessage());
        }
      }
      return Optional.empty();
    });
  }

  @Override
  public void recordVerdict(long id, CommitSha commit, Verdict verdict, String report) {
    inTransaction(connection -> {
      try (PreparedStatement update = connection.prepareStatement(RECORD_VERDICT)) {
        update.setString(1, clock.instant().toString());
        update.setString(2, commit.value());
        update.setString(3, verdict.name());
        update.setString(4, report);
        update.setLong(5, id);
        return finishOne(update, id);
      }
    });
  }

  @Override
  public void recordFailure(long id, String reason) {
    inTransaction(connection -> fail(connection, id, reason));
  }

  /** Un travail sur la base, d'un seul tenant. */
  private interface Work<T> {
    T on(Connection connection) throws SQLException;
  }

  /** La transaction prend tout de suite le droit d'écrire : deux commandes simultanées ne se croisent pas. */
  private <T> T inTransaction(Work<T> work) {
    try (Connection connection = openMigratedDatabase().getConnection()) {
      connection.setAutoCommit(false);
      T result = work.on(connection);
      connection.commit();
      return result;
    } catch (IOException | SQLException | FlywayException e) {
      throw new QueueException("File d'attente impossible à lire ou à écrire : " + database + " (" + e.getMessage()
          + "). Réessayez ; si le fichier est abîmé, déplacez-le : une file neuve sera créée.", e);
    }
  }

  /** Une demande telle qu'elle est écrite dans la base, pas encore vérifiée. */
  private record Row(long id, String owner, String name, String ref) {

    /** Repasse par les mêmes vérifications que la ligne de commande. */
    QueuedProject toProject() {
      return new QueuedProject(id, RepositoryUrl.parse("https://github.com/" + owner + "/" + name), new GitRef(ref));
    }
  }

  private static Optional<Row> takeRow(Connection connection) throws SQLException {
    try (Statement update = connection.createStatement();
        ResultSet taken = update.executeQuery(TAKE_NEXT)) {
      return taken.next()
          ? Optional.of(new Row(taken.getLong("id"), taken.getString("owner"), taken.getString("name"),
              taken.getString("ref")))
          : Optional.empty();
    }
  }

  private int fail(Connection connection, long id, String reason) throws SQLException {
    try (PreparedStatement update = connection.prepareStatement(RECORD_FAILURE)) {
      update.setString(1, clock.instant().toString());
      update.setString(2, reason);
      update.setLong(3, id);
      return finishOne(update, id);
    }
  }

  /** Un résultat qui ne trouve plus sa demande serait perdu sans que personne le sache. */
  private static int finishOne(PreparedStatement update, long id) throws SQLException {
    int finished = update.executeUpdate();
    if (finished != 1) {
      throw new QueueException("La demande n° " + id + " n'est plus en attente : son résultat n'est pas enregistré.",
          null);
    }
    return finished;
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
