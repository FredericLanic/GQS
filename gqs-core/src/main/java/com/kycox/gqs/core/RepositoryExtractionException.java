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

/**
 * Le dépôt est téléchargé, mais ses fichiers ne peuvent pas être écrits : nom interdit par Git ({@code ..}, {@code .git})
 * ou par le système du poste ({@code aux.txt} sous Windows), ou trop long. Le nom n'est pas repris dans le message : il
 * vient d'un inconnu et irait tel quel au terminal.
 */
public final class RepositoryExtractionException extends RepositoryFetchException {

  public RepositoryExtractionException(RepositoryUrl url, Throwable cause) {
    super("Dépôt impossible à extraire sur ce poste (nom de fichier interdit ou trop long ?) : " + url, cause);
  }
}
