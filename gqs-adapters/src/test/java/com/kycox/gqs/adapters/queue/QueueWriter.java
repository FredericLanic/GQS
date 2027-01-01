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

import com.kycox.gqs.adapters.database.DatabaseSettings;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.Requester;
import java.nio.file.Path;

/** Un autre programme qui ajoute des demandes à la même file : {@code <adresse> <fichier du mot de passe> <nombre>}. */
final class QueueWriter {

  private static final Requester HERE = new Requester.ThisComputer();

  private QueueWriter() {
  }

  public static void main(String[] args) {
    PostgresProjectQueue queue = new PostgresProjectQueue(new DatabaseSettings(args[0], "gqs", Path.of(args[1])));
    for (int i = 0; i < Integer.parseInt(args[2]); i++) {
      queue.add(new RepositoryUrl("Autre", "Depot"), new GitRef("la" + i), HERE);
    }
  }
}
