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
package com.kycox.gqs.core;

/** D'où vient l'information sur le projet : elle sert à expliquer le choix à l'utilisateur. */
public enum DetectionSource {
  /** Le fichier {@code gqs.yml} du dépôt. */
  GQS_YML,
  /** Le fichier {@code pom.xml} du dépôt. */
  POM,
  /** Le dépôt n'indique rien : le choix par défaut de GQS. */
  DEFAULT
}
