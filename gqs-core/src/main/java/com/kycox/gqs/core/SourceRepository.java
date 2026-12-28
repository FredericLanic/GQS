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

import java.nio.file.Path;

/** Accès au code d'un dépôt distant ; mis en œuvre par un adaptateur. */
@FunctionalInterface
public interface SourceRepository {

  /**
   * Clone le dépôt dans le dossier donné et le place sur la référence demandée.
   *
   * @throws RepositoryNotFoundException le dépôt n'existe pas ou n'est pas accessible
   * @throws UnknownRefException la référence n'existe pas dans le dépôt
   * @throws RepositoryTooLargeException le dépôt dépasse une limite de taille ou de nombre
   * @throws RepositoryExtractionException les fichiers du dépôt ne peuvent pas être écrits sur ce poste
   */
  ClonedRepository fetch(RepositoryUrl url, GitRef ref, Path directory);
}
