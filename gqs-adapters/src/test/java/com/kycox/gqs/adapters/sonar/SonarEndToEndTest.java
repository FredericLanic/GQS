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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.kycox.gqs.adapters.detection.MavenProjectDetector;
import com.kycox.gqs.adapters.docker.RealDocker;
import com.kycox.gqs.adapters.maven.MavenBuildRecipe;
import com.kycox.gqs.adapters.sandbox.DockerSandbox;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.AnalysisRequest;
import com.kycox.gqs.core.BuildProject;
import com.kycox.gqs.core.BuildStatus;
import com.kycox.gqs.core.BuiltProject;
import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.ProjectDescription;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.StepResult;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * De bout en bout, avec un vrai Docker et un vrai SonarQube : build d'un petit projet Maven avec JaCoCo, puis analyse
 * par le scanner du conteneur de confiance, deux fois de suite. Sauté sans Sonar. Variables :
 * {@code GQS_E2E_SONAR_URL} (adresse vue du poste), {@code GQS_E2E_SONAR_NETWORK} (réseau fermé où Sonar a l'alias
 * {@code sonarqube}) et {@code GQS_SONAR_TOKEN} (jeton du compte {@code gqs-analyse}). Le workflow
 * {@code analyse-sonar.yml} les fournit ; pour un essai à la main, voir le README.
 */
class SonarEndToEndTest {

  private static final Path SAMPLE = Path.of("src", "test", "resources", "sample-maven");
  private static final String JACOCO = """
      <plugin>
        <groupId>org.jacoco</groupId>
        <artifactId>jacoco-maven-plugin</artifactId>
        <version>0.8.16</version>
        <executions>
          <execution><goals><goal>prepare-agent</goal></goals></execution>
          <execution><id>report</id><phase>verify</phase><goals><goal>report</goal></goals></execution>
        </executions>
      </plugin>
      </plugins>""";

  @TempDir
  Path work;

  @Test
  void analysesABuiltProjectTwiceInARow() throws IOException {
    String url = System.getenv("GQS_E2E_SONAR_URL");
    assumeTrue(url != null && System.getenv(SonarToken.VARIABLE) != null && RealDocker.runsLinuxContainers(),
        "Sonar ou Docker absent : analyse de bout en bout non essayée");
    StepResult image = RealDocker.run(Duration.ofMinutes(10), "build", "--build-arg", "JDK=21",
        "--tag", "gqs-maven:21", Path.of("..", "infra", "sandbox").toString());
    assertThat(image.succeeded()).as(image.output()).isTrue();
    Path sources = sampleWithJacoco();
    ProjectDescription project = new MavenProjectDetector().detect(sources);
    List<String> warnings = new ArrayList<>();
    DockerSandbox sandbox = new DockerSandbox("gqs-maven", ResourceLimits.DEFAULTS, warnings::add);
    SonarSettings settings = new SonarSettings(URI.create(url), "http://sonarqube:9000",
        System.getenv().getOrDefault("GQS_E2E_SONAR_NETWORK", "gqs-sonar_scan"), SonarSettings.defaults().scannerImage());
    SonarCodeAnalyser analyser = SonarCodeAnalyser.create(settings,
        SonarToken.fromEnvironment(System.getenv()).orElseThrow(), ResourceLimits.DEFAULTS, warnings::add);
    analyser.checkReady();

    try (BuiltProject built = new BuildProject(sandbox, new MavenBuildRecipe()).build(sources, project)) {
      assertThat(built.result().status()).as(built.result().output()).isEqualTo(BuildStatus.SUCCEEDED);
      AnalysisRequest request = new AnalysisRequest(new RepositoryUrl("gqs-essai", "sample-maven"),
          new CommitSha("0123456789abcdef0123456789abcdef01234567"), sources, built.outputs());

      QualityReport first = analyser.analyse(request);
      QualityReport second = analyser.analyse(request);

      for (QualityReport report : List.of(first, second)) {
        assertThat(report.measures().linesOfCode()).isPositive();
        assertThat(report.measures().coverage()).hasValueSatisfying(coverage -> assertThat(coverage).isPositive());
        assertThat(report.dashboard()).contains("/dashboard?id=gqs%3Agqs-essai%3Asample-maven");
      }
    }
    assertThat(warnings).isEmpty();
  }

  /** Le petit projet de test, avec JaCoCo comme en ont les vrais projets. */
  private Path sampleWithJacoco() throws IOException {
    Path copy = work.resolve("sample");
    try (Stream<Path> files = Files.walk(SAMPLE)) {
      for (Path file : files.toList()) {
        Path target = copy.resolve(SAMPLE.relativize(file).toString());
        if (Files.isDirectory(file)) {
          Files.createDirectories(target);
        } else {
          Files.writeString(target, Files.readString(file).replace("</plugins>", JACOCO));
        }
      }
    }
    return copy;
  }
}
