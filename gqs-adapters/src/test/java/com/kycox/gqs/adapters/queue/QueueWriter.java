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
package com.kycox.gqs.adapters.queue;

import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.RepositoryUrl;
import java.nio.file.Path;

/** Un autre programme qui ajoute des demandes à la même file : {@code <fichier> <nombre>}. */
final class QueueWriter {

  private QueueWriter() {
  }

  public static void main(String[] args) {
    SqliteProjectQueue queue = new SqliteProjectQueue(Path.of(args[0]));
    for (int i = 0; i < Integer.parseInt(args[1]); i++) {
      queue.add(new RepositoryUrl("Autre", "Depot"), new GitRef("la" + i));
    }
  }
}
