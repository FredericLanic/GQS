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
package com.kycox.gqs.adapters.database;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.postgresql.ds.PGSimpleDataSource;

/**
 * La base PostgreSQL de GQS (D68), dont Flyway tient le schéma à jour. Elle n'est jointe qu'au premier usage : les
 * commandes de GQS qui n'en ont pas besoin s'en passent. Une écriture prend un verrou commun à tous les programmes de
 * GQS ; une lecture n'en prend pas.
 */
public final class GqsDatabase {

  /** Un travail sur la base, d'un seul tenant. */
  public interface Work<T> {
    T on(Connection connection) throws SQLException;
  }

  /** Comment une panne est signalée : chaque usage de la base a sa propre exception. */
  public interface Failure {
    RuntimeException of(String detail, Throwable cause);
  }

  /** Le temps laissé à une autre commande GQS pour finir d'écrire. */
  private static final int LOCK_TIMEOUT_SECONDS = 10;
  private static final int CONNECT_TIMEOUT_SECONDS = 5;
  /** Au-delà du verrou : une base qui ne répond plus ne bloque pas GQS sans fin. */
  private static final int ANSWER_TIMEOUT_SECONDS = 30;
  /** Le numéro du verrou des écritures : « gqs » suivi de 1. */
  public static final long WRITE_LOCK = 0x67717301L;
  private static final String MIGRATIONS = "classpath:com/kycox/gqs/adapters/database/migration";

  /**
   * Les dates gardées en texte ont une fraction de longueur variable : seuls ces premiers caractères se comparent, avec
   * {@code left(colonne, 19) COLLATE "C"}.
   */
  private static final int SECONDS_PRECISION = "2026-01-01T00:00:00".length();

  /** Un instant tel qu'il se compare aux dates de la base. */
  public static String toTheSecond(Instant moment) {
    return moment.toString().substring(0, SECONDS_PRECISION);
  }

  private final DatabaseSettings settings;
  private final Failure failure;
  /** Le schéma est mis à jour au premier usage, et de nouveau après une erreur : la base a pu être recréée. */
  private volatile boolean migrated;

  public GqsDatabase(DatabaseSettings settings, Failure failure) {
    this.settings = settings;
    this.failure = failure;
  }

  /** Une lecture seule : elle ne prend pas le verrou des écritures. */
  public <T> T reading(Work<T> work) {
    try (Connection connection = connect()) {
      return work.on(connection);
    } catch (SQLException | FlywayException e) {
      throw unreachable(e);
    }
  }

  /** La transaction commence par le verrou des écritures : deux commandes simultanées ne se croisent pas. */
  public <T> T inTransaction(Work<T> work) {
    try (Connection connection = connect()) {
      connection.setAutoCommit(false);
      lockWrites(connection);
      T result = work.on(connection);
      connection.commit();
      return result;
    } catch (SQLException | FlywayException e) {
      throw unreachable(e);
    }
  }

  /** Le verrou est rendu avec la transaction, même si le programme est tué. */
  private static void lockWrites(Connection connection) throws SQLException {
    try (Statement statement = connection.createStatement()) {
      statement.execute("SET LOCAL lock_timeout = '" + LOCK_TIMEOUT_SECONDS + "s'");
      statement.execute("SELECT pg_advisory_xact_lock(" + WRITE_LOCK + ")");
    }
  }

  private RuntimeException unreachable(Exception cause) {
    migrated = false;
    // Flyway entoure l'erreur de la base d'un long rapport : seule l'erreur de la base est montrée.
    Throwable reason = cause.getCause() instanceof SQLException database ? database : cause;
    return failure.of(settings.url() + " (" + reason.getMessage() + "). Vérifiez que la base de GQS est démarrée "
        + "(infra/database/start-database), puis réessayez.", cause);
  }

  /** Le mot de passe est relu à chaque connexion : il n'est gardé nulle part. */
  private Connection connect() throws SQLException {
    PGSimpleDataSource source = new PGSimpleDataSource();
    source.setURL(settings.url());
    source.setUser(settings.user());
    source.setPassword(password());
    source.setConnectTimeout(CONNECT_TIMEOUT_SECONDS);
    source.setSocketTimeout(ANSWER_TIMEOUT_SECONDS);
    if (!migrated) {
      Flyway.configure().dataSource(source).locations(MIGRATIONS).load().migrate();
      migrated = true;
    }
    return source.getConnection();
  }

  private String password() {
    try {
      return Files.readString(settings.passwordFile()).strip();
    } catch (NoSuchFileException missing) {
      throw failure.of("mot de passe de la base absent : " + settings.passwordFile()
          + ". Le script infra/database/start-database l'écrit.", missing);
    } catch (IOException e) {
      throw failure.of("impossible de lire le mot de passe de la base : " + settings.passwordFile(), e);
    }
  }
}
