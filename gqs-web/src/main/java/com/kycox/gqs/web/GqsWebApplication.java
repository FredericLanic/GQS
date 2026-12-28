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
package com.kycox.gqs.web;

import com.kycox.gqs.adapters.home.GqsHome;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.Map;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * L'API web de GQS : elle ajoute des dépôts à la file, les liste, dit où ils en sont et supprime les
 * demandes en attente. Elle ne lance aucune analyse.
 */
@SpringBootApplication
public class GqsWebApplication {

  public static void main(String[] args) {
    start(args);
  }

  static ConfigurableApplicationContext start(String... args) {
    keepSqliteNativeCodeInGqsHome();
    SpringApplication application = new SpringApplication(GqsWebApplication.class);
    // Seulement la configuration du jar : un application.properties du dossier courant, qui peut être celui d'un dépôt
    // inconnu, n'est pas lu.
    application.setDefaultProperties(Map.of("spring.config.location", "classpath:/application.properties"));
    return application.run(args);
  }

  /** Comme la ligne de commande : SQLite n'écrit pas son code natif dans le dossier temporaire commun. */
  private static void keepSqliteNativeCodeInGqsHome() {
    try {
      Files.createDirectories(GqsHome.directory());
    } catch (IOException e) {
      throw new UncheckedIOException("Impossible de créer le dossier " + GqsHome.directory(), e);
    }
    System.setProperty("org.sqlite.tmpdir", GqsHome.directory().toString());
  }
}
