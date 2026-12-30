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

import com.kycox.gqs.core.AccountException;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.ProjectDetectionException;
import com.kycox.gqs.core.QueueException;
import com.kycox.gqs.core.RepositoryFetchException;
import com.kycox.gqs.core.SandboxException;
import java.io.PrintWriter;

/**
 * Les échecs prévus : un dépôt impossible à récupérer, un projet non pris en charge, un bac à sable ou Sonar en panne, une
 * file d'attente illisible, des comptes impossibles à écrire. Ils s'annoncent simplement ; toute autre erreur est un défaut de GQS et garde sa pile d'appels.
 */
final class ExpectedFailures {

  private ExpectedFailures() {
  }

  static boolean include(Exception error) {
    return error instanceof RepositoryFetchException || error instanceof ProjectDetectionException
        || error instanceof SandboxException || error instanceof AnalysisException
        || error instanceof QueueException || error instanceof AccountException;
  }

  static void print(Exception error, PrintWriter err) {
    err.println(error.getMessage());
    if (error instanceof SandboxException) {
      err.println("Vérifiez que Docker tourne et que l'image existe, par exemple pour Java 21 : "
          + "docker build --build-arg JDK=21 -t " + GqsCommand.BUILD_IMAGE + ":21 infra/sandbox (JDK : 17, 21 ou 25)");
    }
  }
}
