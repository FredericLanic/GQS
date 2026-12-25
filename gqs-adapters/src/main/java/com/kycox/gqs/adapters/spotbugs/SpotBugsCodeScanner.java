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

import com.kycox.gqs.adapters.docker.ProcessDockerCli;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.BuildOutputs;
import com.kycox.gqs.core.CodeFindings;
import com.kycox.gqs.core.CodeSecurityScanner;
import com.kycox.gqs.core.StepResult;
import java.util.List;
import java.util.function.Consumer;

/**
 * La recherche de problèmes de sécurité dans le code Java par SpotBugs et Find Security Bugs, dans le conteneur de
 * confiance. Le code de sortie dit si l'outil a pu travailler (0) ; le rapport dit ce qu'il a trouvé et combien de classes
 * il a lues.
 */
public final class SpotBugsCodeScanner implements CodeSecurityScanner {

  private final SpotBugsContainer container;

  /** La recherche avec le vrai Docker. */
  public static SpotBugsCodeScanner create(SpotBugsSettings settings, ResourceLimits limits,
      Consumer<String> warnings) {
    return new SpotBugsCodeScanner(
        new SpotBugsContainer(new ProcessDockerCli(List.of("docker")), settings, limits, warnings));
  }

  SpotBugsCodeScanner(SpotBugsContainer container) {
    this.container = container;
  }

  @Override
  public CodeFindings scan(BuildOutputs outputs) {
    StepResult result = container.scan(outputs);
    if (result.timedOut()) {
      throw new AnalysisException("SpotBugs a dépassé sa durée maximale.");
    }
    if (!result.succeeded()) {
      // Le journal de l'outil peut citer des noms de classes choisis par le dépôt : il n'est pas repris.
      throw new AnalysisException("SpotBugs a échoué (code " + result.exitCode() + ").");
    }
    SpotBugsReport.Summary summary = SpotBugsReport.read(result.output());
    // Un problème que le résumé compte mais dont la priorité n'est pas lisible passe pour haute : dans le doute, on refuse.
    int unreadable = Math.max(0, summary.bugs() - summary.high() - summary.medium());
    int high = summary.high() + unreadable;
    return high + summary.medium() > 0
        ? CodeFindings.found(high, summary.medium(), summary.examples(), summary.classesRead())
        : CodeFindings.none(summary.classesRead());
  }

  @Override
  public void cancel() {
    container.cancel();
  }
}
