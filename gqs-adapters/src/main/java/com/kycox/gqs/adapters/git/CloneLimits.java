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
package com.kycox.gqs.adapters.git;

import java.time.Duration;

/**
 * Ce qu'un clone a le droit de prendre. Deux tailles, car un dépôt de quelques Ko peut contenir des Go de zéros une fois
 * extrait.
 *
 * @param duration        durée maximale, téléchargement et extraction
 * @param downloadedBytes taille maximale des objets Git reçus, historique compris
 * @param objects         nombre maximal d'objets Git reçus, historique compris : JGit garde chacun en mémoire
 * @param extractedBytes  taille maximale des fichiers du commit jugé
 * @param entries         nombre maximal de fichiers et de dossiers du commit jugé
 */
public record CloneLimits(Duration duration, long downloadedBytes, int objects, long extractedBytes,
    int entries) {

  static final long MEGABYTE = 1024L * 1024;

  /**
   * 1 Go à télécharger, 1 Go de fichiers, 100 000 fichiers et dossiers, 10 minutes (D48) ; 5 millions d'objets, soit
   * environ 350 Mo de mémoire, estimés (D57).
   */
  public static final CloneLimits DEFAULTS =
      new CloneLimits(Duration.ofMinutes(10), 1024 * MEGABYTE, 5_000_000, 1024 * MEGABYTE, 100_000);
}
