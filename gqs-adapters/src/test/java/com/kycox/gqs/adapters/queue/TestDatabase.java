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

import com.kycox.gqs.adapters.database.DatabaseSettings;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import org.flywaydb.core.Flyway;

/**
 * Une base PostgreSQL vide pour un essai, sans Docker : les essais tournent aussi dans le bac à sable de GQS (D69). Un
 * seul serveur par programme de test, arrêté à la fin ; la base de ce poste n'est jamais touchée. Ses données sont sous
 * {@code target} : le dossier temporaire du bac à sable est en mémoire, et trop petit.
 */
public final class TestDatabase {

  private static final String USER = "gqs";
  private static final String PASSWORD = "mot-de-passe-d-essai";
  /** {@code postgres}, qui prépare les bases, entre sans mot de passe ; {@code gqs} doit donner le sien. */
  private static final String ACCESS = """
      host all postgres 127.0.0.1/32 trust
      host all postgres ::1/128 trust
      host all gqs 127.0.0.1/32 scram-sha-256
      """;
  private static final String NAME = "essai";
  /** Large : les programmes sont dépliés au premier démarrage, parfois sur une machine chargée. */
  private static final Duration START_WAIT = Duration.ofSeconds(60);

  private static EmbeddedPostgres server;

  private TestDatabase() {
  }

  /**
   * La base du serveur, vidée : les essais d'un programme se suivent. Vider le schéma coûte bien moins que créer une base,
   * qui copie un millier de fichiers.
   */
  public static TestDatabase emptied() {
    TestDatabase database = new TestDatabase();
    try (Connection connection = database.connect();
        Statement statement = connection.createStatement()) {
      statement.execute("DROP SCHEMA public CASCADE");
      statement.execute("CREATE SCHEMA public");
    } catch (SQLException e) {
      throw new IllegalStateException("Base d'essai impossible à vider", e);
    }
    return database;
  }

  private static void prepare(EmbeddedPostgres started) {
    try (Connection connection = started.getPostgresDatabase().getConnection();
        Statement statement = connection.createStatement()) {
      statement.execute("CREATE ROLE " + USER + " LOGIN SUPERUSER PASSWORD '" + PASSWORD + "'");
      statement.execute("CREATE DATABASE " + NAME);
    } catch (SQLException e) {
      throw new IllegalStateException("Base d'essai impossible à préparer", e);
    }
  }

  private static synchronized EmbeddedPostgres server() {
    if (server == null) {
      EmbeddedPostgres started = start();
      prepare(started);
      server = started;
    }
    return server;
  }

  private static EmbeddedPostgres start() {
    try {
      Path folder = Files.createTempDirectory(Files.createDirectories(Path.of("target").toAbsolutePath()), "postgres");
      return EmbeddedPostgres.builder()
          .setDataDirectory(folder.resolve("data"))
          // Écrit dans les données, et non désigné par une option : zonky coupe un chemin contenant une espace.
          .setDataDirectoryCustomizer(data -> allowOnlyLocalAccess(data.toPath()))
          .setPGStartupWait(START_WAIT)
          .start();
    } catch (IOException e) {
      throw new UncheckedIOException("Serveur d'essai impossible à démarrer", e);
    }
  }

  private static void allowOnlyLocalAccess(Path data) {
    try {
      Files.writeString(data.resolve("pg_hba.conf"), ACCESS);
    } catch (IOException e) {
      throw new UncheckedIOException("Accès au serveur d'essai impossible à écrire", e);
    }
  }

  public String name() {
    return NAME;
  }

  public int port() {
    return server().getPort();
  }

  public String url() {
    return "jdbc:postgresql://127.0.0.1:" + port() + "/" + NAME;
  }

  /** Les réglages de GQS pour cette base, avec le mot de passe écrit dans le dossier donné. */
  public DatabaseSettings settings(Path folder) {
    Path passwordFile = folder.resolve("database.password");
    writePassword(passwordFile);
    return new DatabaseSettings(url(), USER, passwordFile);
  }

  public void writePassword(Path file) {
    try {
      Files.createDirectories(file.toAbsolutePath().getParent());
      Files.writeString(file, PASSWORD);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Le schéma tel qu'une version précédente de GQS l'a laissé. */
  public void migrateUpTo(String version) {
    Flyway.configure()
        .dataSource(url(), USER, PASSWORD)
        .locations("classpath:com/kycox/gqs/adapters/database/migration")
        .target(version)
        .load()
        .migrate();
  }

  /** Pour lire ou abîmer la base sans passer par GQS. */
  public Connection connect() throws SQLException {
    return DriverManager.getConnection(url(), USER, PASSWORD);
  }
}
