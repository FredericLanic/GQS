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

import com.kycox.gqs.adapters.sandbox.DockerBuildOutputs;
import com.kycox.gqs.core.AnalysisRequest;
import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.RepositoryUrl;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class SonarPropertiesTest {

  private static final CommitSha COMMIT = new CommitSha("0123456789abcdef0123456789abcdef01234567");

  static AnalysisRequest request(String owner, String name) {
    return new AnalysisRequest(new RepositoryUrl(owner, name), COMMIT, Path.of("clone"),
        new DockerBuildOutputs("gqs-1234-work"));
  }

  @Test
  void aProjectKeyIsInLowerCaseAndNeverOnlyDigits() {
    assertThat(SonarProperties.projectKey(new RepositoryUrl("FredericLanic", "GQS"))).isEqualTo("gqs:fredericlanic:gqs");
    assertThat(SonarProperties.projectKey(new RepositoryUrl("1234", "5678"))).isEqualTo("gqs:1234:5678");
  }

  @Test
  void everyPropertyIsFixedExceptTheNameAndTheCommit() {
    assertThat(SonarProperties.arguments(request("auteur", "depot"), "http://sonarqube:9000"))
        .containsExactly(
            "-Dproject.settings=/scan/empty.properties",
            "-Dsonar.host.url=http://sonarqube:9000",
            "-Dsonar.projectKey=gqs:auteur:depot",
            "-Dsonar.projectName=auteur/depot",
            "-Dsonar.projectVersion=0123456789abcdef0123456789abcdef01234567",
            "-Dsonar.sourceEncoding=UTF-8",
            "-Dsonar.projectBaseDir=/scan/src",
            "-Dsonar.sources=.",
            "-Dsonar.tests=.",
            "-Dsonar.inclusions=**/src/main/java/**/*.java",
            "-Dsonar.test.inclusions=**/src/test/java/**/*.java",
            "-Dsonar.exclusions=**/src/test/**",
            "-Dsonar.java.binaries=/build/src/**/target/classes",
            "-Dsonar.java.test.binaries=/build/src/**/target/test-classes",
            "-Dsonar.java.libraries=/build/home/.m2/repository/**/*.jar",
            "-Dsonar.coverage.jacoco.xmlReportPaths=/build/src/**/target/site/jacoco*/jacoco*.xml",
            "-Dsonar.scm.disabled=true",
            "-Dsonar.qualitygate.wait=false");
  }

  @Test
  void theScannerSettingsAreOurs() {
    SonarSettings settings = SonarSettings.defaults();

    assertThat(settings.network()).isEqualTo("gqs-sonar_scan");
    assertThat(settings.scannerHostUrl()).isEqualTo("http://sonarqube:9000");
    assertThat(settings.scannerImage()).contains("@sha256:");
  }
}
