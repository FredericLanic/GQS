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
package com.kycox.gqs.adapters.gitleaks;

/**
 * Avec quoi on cherche les secrets.
 *
 * @param image image de Gitleaks, fixée par empreinte
 */
public record GitleaksSettings(String image) {

  /**
   * Image officielle de Gitleaks 8.30.1, fixée par empreinte. Pas suivie par Dependabot : elle se met à jour à la main,
   * avec un essai sur un dépôt qui contient un faux secret.
   */
  static final String DEFAULT_IMAGE = "zricethezav/gitleaks@sha256:"
      + "c00b6bd0aeb3071cbcb79009cb16a60dd9e0a7c60e2be9ab65d25e6bc8abbb7f";

  public static GitleaksSettings defaults() {
    return new GitleaksSettings(DEFAULT_IMAGE);
  }
}
