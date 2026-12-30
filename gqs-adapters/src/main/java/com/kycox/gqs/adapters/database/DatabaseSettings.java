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

import com.kycox.gqs.adapters.home.GqsHome;
import java.nio.file.Path;

/**
 * Où est la base de GQS. Le mot de passe reste dans son fichier : ni l'adresse ni cet objet ne le portent.
 *
 * @param url          l'adresse JDBC, sans mot de passe
 * @param user         le compte de la base
 * @param passwordFile le fichier qui contient le mot de passe
 */
public record DatabaseSettings(String url, String user, Path passwordFile) {

  /**
   * La base de ce poste, celle de {@code infra/database}. Les propriétés Java {@code gqs.db.port} et {@code gqs.db.name}
   * en désignent une autre, pour les essais.
   */
  public static DatabaseSettings local() {
    int port = Integer.getInteger("gqs.db.port", 5433);
    String name = System.getProperty("gqs.db.name", "gqs");
    return new DatabaseSettings("jdbc:postgresql://127.0.0.1:" + port + "/" + name, "gqs",
        GqsHome.databasePasswordFile());
  }
}
