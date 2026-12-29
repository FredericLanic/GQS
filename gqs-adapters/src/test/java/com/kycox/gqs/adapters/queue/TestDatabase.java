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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicInteger;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Une base PostgreSQL neuve pour un essai. Un seul conteneur par programme de test, arrêté par Testcontainers à la fin ;
 * la base de ce poste n'est jamais touchée. Sans Docker, les essais échouent.
 */
public final class TestDatabase {

  private static final String USER = "gqs";
  private static final String PASSWORD = "mot-de-passe-d-essai";
  private static final AtomicInteger NUMBER = new AtomicInteger();

  private static PostgreSQLContainer server;

  private final String name;

  private TestDatabase(String name) {
    this.name = name;
  }

  public static TestDatabase create() {
    String name = "essai" + NUMBER.incrementAndGet();
    try (Connection connection = server().createConnection("");
        Statement statement = connection.createStatement()) {
      statement.execute("CREATE DATABASE " + name);
    } catch (SQLException e) {
      throw new IllegalStateException("Base d'essai impossible à créer", e);
    }
    return new TestDatabase(name);
  }

  private static synchronized PostgreSQLContainer server() {
    if (server == null) {
      server = new PostgreSQLContainer("postgres:18").withUsername(USER).withPassword(PASSWORD);
      server.start();
    }
    return server;
  }

  public String name() {
    return name;
  }

  public int port() {
    return server().getMappedPort(5432);
  }

  public String url() {
    return "jdbc:postgresql://127.0.0.1:" + port() + "/" + name;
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

  /** Pour lire ou abîmer la base sans passer par GQS. */
  public Connection connect() throws SQLException {
    return DriverManager.getConnection(url(), USER, PASSWORD);
  }
}
