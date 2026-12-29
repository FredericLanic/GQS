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
package com.kycox.gqs.cli;

import java.io.IOException;
import java.nio.file.Path;

/** Les dossiers de travail où les dépôts sont clonés. */
interface WorkingDirectories {

  /** Un nouveau dossier vide que l'utilisateur veut garder : rangé à part de ceux que le ménage supprime. */
  Path createKept() throws IOException;

  /** Un nouveau dossier vide, à supprimer après l'analyse ; s'il reste, un prochain ménage le supprime. */
  Path createTemporary() throws IOException;

  /** Supprime le dossier et tout son contenu. */
  void delete(Path directory) throws IOException;
}
