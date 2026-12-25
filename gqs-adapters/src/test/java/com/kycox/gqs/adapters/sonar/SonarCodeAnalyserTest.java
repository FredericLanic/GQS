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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.adapters.docker.DockerCli;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.GateStatus;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.StepResult;
import com.kycox.gqs.core.RepositoryAnalysisException;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** L'enchaînement : dernier calcul connu, scanner, attente du nouveau calcul, lecture du rapport. */
class SonarCodeAnalyserTest {

  private FakeSonarServer sonar;
  private final List<String> events = new ArrayList<>();
  private StepResult scannerResult = new StepResult(0, false, "");
  private SonarCodeAnalyser analyser;

  @BeforeEach
  void start() throws IOException {
    sonar = new FakeSonarServer();
    SonarToken token = new SonarToken("squ_secret");
    SonarClient client = new SonarClient(URI.create("http://127.0.0.1:" + sonar.port()), token, Duration.ofMillis(10));
    DockerCli docker = (arguments, environment, timeout) -> {
      if (arguments.getFirst().equals("run")) {
        events.add("scanner");
        return scannerResult;
      }
      return new StepResult(0, false, "");
    };
    analyser = new SonarCodeAnalyser(client,
        new SonarScannerContainer(docker, SonarSettings.defaults(), token, ResourceLimits.DEFAULTS, events::add));
  }

  @AfterEach
  void stop() {
    sonar.stop();
  }

  private void prepareSonar() {
    sonar.answer("/api/ce/component", "200 {\"queue\":[],\"current\":{\"id\":\"avant\",\"status\":\"SUCCESS\"}}",
        "200 {\"queue\":[],\"current\":{\"id\":\"apres\",\"status\":\"SUCCESS\"}}");
    sonar.answer("/api/qualitygates/project_status", "200 {\"projectStatus\":{\"status\":\"OK\"}}");
    sonar.answer("/api/metrics/search", "200 {\"metrics\":[]}");
  }

  @Test
  void givesTheReportOfTheNewAnalysis() {
    prepareSonar();

    QualityReport report = analyser.analyse(SonarPropertiesTest.request("auteur", "depot"));

    assertThat(report.gate()).isEqualTo(GateStatus.PASSED);
    assertThat(report.dashboard()).contains("/dashboard?id=gqs%3Aauteur%3Adepot");
    assertThat(events).containsExactly("scanner");
  }

  @Test
  void explainsAScannerThatFailed() {
    prepareSonar();
    scannerResult = new StepResult(3, false, "ligne 1\nERREUR : projet refusé");

    assertThatThrownBy(() -> analyser.analyse(SonarPropertiesTest.request("auteur", "depot")))
        .isInstanceOf(RepositoryAnalysisException.class).hasMessageContaining("code 3").hasMessageContaining("projet refusé");
  }

  @Test
  void doesNotBlameTheRepositoryWhenDockerCannotRunTheScanner() {
    prepareSonar();
    scannerResult = new StepResult(125, false, "network gqs-sonar_scan not found");

    assertThatThrownBy(() -> analyser.analyse(SonarPropertiesTest.request("auteur", "depot")))
        .isExactlyInstanceOf(AnalysisException.class).hasMessageContaining("gqs-sonar_scan not found");
  }

  @Test
  void explainsAScannerThatTookTooLong() {
    prepareSonar();
    scannerResult = new StepResult(-1, true, "");

    assertThatThrownBy(() -> analyser.analyse(SonarPropertiesTest.request("auteur", "depot")))
        .isInstanceOf(RepositoryAnalysisException.class).hasMessageContaining("durée maximale");
  }

  @Test
  void checksThatSonarIsReady() {
    sonar.answer("/api/system/status", "200 {\"status\":\"UP\"}");
    sonar.answer("/api/authentication/validate", "200 {\"valid\":true}");

    analyser.checkReady();
    analyser.cancel();
  }
}
