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
package com.kycox.gqs.adapters.spotbugs;

/**
 * Avec quoi on cherche les problèmes de sécurité dans le code Java.
 *
 * @param image image de SpotBugs et de Find Security Bugs, construite à la main depuis {@code infra/spotbugs}
 */
public record SpotBugsSettings(String image) {

  /**
   * L'image locale (SpotBugs 4.10.5, Find Security Bugs 1.14.0). Elle n'est pas téléchargée : si elle n'existe pas, GQS
   * dit comment la construire. Ses versions se mettent à jour à la main, avec un essai sur un code connu pour ses
   * problèmes.
   */
  static final String DEFAULT_IMAGE = "gqs-spotbugs:4.10.5-1.14.0";

  public static SpotBugsSettings defaults() {
    return new SpotBugsSettings(DEFAULT_IMAGE);
  }
}
