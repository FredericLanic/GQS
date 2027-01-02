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
package com.kycox.gqs.adapters.trivy;

/**
 * Avec quoi on cherche les bibliothèques vulnérables.
 *
 * @param image image de Trivy, fixée par empreinte
 * @param cacheVolume volume où Trivy garde sa base de vulnérabilités, d'une analyse à l'autre
 */
public record TrivySettings(String image, String cacheVolume) {

  /**
   * Image officielle de Trivy 0.77.0, fixée par empreinte. Pas suivie par Dependabot : elle se met à jour à la main,
   * avec un essai sur un dépôt qui contient une bibliothèque connue pour sa faille.
   */
  static final String DEFAULT_IMAGE = "aquasec/trivy@sha256:"
      + "6c905f47039ccead7e05e9c452b9a880e02d5a410d7eb6b70fa71fd9f7f54a36";

  public static TrivySettings defaults() {
    return new TrivySettings(DEFAULT_IMAGE, "gqs-trivy-cache");
  }
}
