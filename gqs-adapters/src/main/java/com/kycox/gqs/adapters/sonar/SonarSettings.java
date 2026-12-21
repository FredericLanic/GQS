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
package com.kycox.gqs.adapters.sonar;

import java.net.URI;

/**
 * Où est Sonar et avec quoi on l'analyse.
 *
 * @param hostUrl adresse du serveur vue depuis le poste (l'API de Sonar)
 * @param scannerHostUrl adresse du serveur vue depuis le conteneur du scanner, sur le réseau fermé
 * @param network réseau Docker fermé où ne se trouve que Sonar (voir {@code infra/sonar/docker-compose.yml})
 * @param scannerImage image du scanner, fixée par empreinte
 */
public record SonarSettings(URI hostUrl, String scannerHostUrl, String network, String scannerImage) {

  /**
   * Image officielle du scanner (Java 21 LTS, D26), fixée par empreinte. Pas suivie par Dependabot : elle se met à jour
   * à la main, avec la version de SonarQube.
   */
  static final String SCANNER_IMAGE = "sonarsource/sonar-scanner-cli@sha256:"
      + "8bb84373f00346f9a579adb7ccb2999f8cd050ab7167fa9ae08a16069de03c84";

  public static SonarSettings defaults() {
    return new SonarSettings(URI.create("http://localhost:9000"), "http://sonarqube:9000", "gqs-sonar_scan",
        SCANNER_IMAGE);
  }
}
