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
package com.kycox.gqs.adapters.sonar;

import com.kycox.gqs.adapters.docker.ProcessDockerCli;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.AnalysisRequest;
import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.RepositoryAnalysisException;
import com.kycox.gqs.core.StepResult;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;

/** L'analyse par SonarQube : le scanner dans le conteneur de confiance, puis la lecture du résultat par l'API. */
public final class SonarCodeAnalyser implements CodeAnalyser {

  private static final Duration CALCULATION_TIMEOUT = Duration.ofMinutes(20);
  /** Ce qui suffit en général à comprendre un échec du scanner. */
  private static final int SHOWN_LINES = 20;
  /** Le code de {@code docker run} quand Docker lui-même a échoué, avant de lancer le conteneur. */
  private static final int DOCKER_FAILURE = 125;

  private final SonarClient client;
  private final SonarScannerContainer scanner;

  /** L'analyse avec les vrais Docker et Sonar ; le jeton ne va qu'au conteneur du scanner et au client de l'API. */
  public static SonarCodeAnalyser create(SonarSettings settings, SonarToken token, ResourceLimits limits,
      Consumer<String> warnings) {
    SonarClient client = new SonarClient(settings.hostUrl(), token, Duration.ofSeconds(2));
    return new SonarCodeAnalyser(client,
        new SonarScannerContainer(new ProcessDockerCli(List.of("docker")), settings, token, limits, warnings));
  }

  SonarCodeAnalyser(SonarClient client, SonarScannerContainer scanner) {
    this.client = client;
    this.scanner = scanner;
  }

  @Override
  public void checkReady() {
    client.checkReady();
  }

  @Override
  public QualityReport analyse(AnalysisRequest request) {
    String key = SonarProperties.projectKey(request.repository());
    String previous = client.latestTask(key);
    StepResult scanned = scanner.scan(request);
    if (!scanned.succeeded()) {
      throw failure(scanned);
    }
    client.awaitAnalysis(key, previous, CALCULATION_TIMEOUT);
    return client.report(key);
  }

  @Override
  public void cancel() {
    scanner.cancel();
  }

  /** Docker qui ne peut pas lancer le scanner est une panne ; un scanner qui a tourné et échoué désigne le dépôt. */
  private static AnalysisException failure(StepResult scanned) {
    if (scanned.timedOut()) {
      return new RepositoryAnalysisException("Le scanner Sonar a dépassé sa durée maximale.");
    }
    String message = "Le scanner Sonar a échoué (code " + scanned.exitCode() + ") :\n" + lastLines(scanned.output());
    return scanned.exitCode() == DOCKER_FAILURE
        ? new AnalysisException(message) : new RepositoryAnalysisException(message);
  }

  private static String lastLines(String output) {
    List<String> lines = output.lines().toList();
    return String.join("\n", lines.subList(Math.max(0, lines.size() - SHOWN_LINES), lines.size()));
  }
}
