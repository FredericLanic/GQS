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
package com.kycox.gqs.adapters.trivy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.kycox.gqs.adapters.docker.ProcessDockerCli;
import com.kycox.gqs.adapters.docker.RealDocker;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.adapters.trusted.SourceCopy;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.LibraryFinding;
import com.kycox.gqs.core.LibraryFindings;
import com.kycox.gqs.core.StepResult;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Le vrai Trivy, avec un vrai Docker. Sauté s'il n'y a pas de Docker, ou si l'image ou la base ne se télécharge pas ;
 * la CI en a un. La base (environ 150 Mo) est gardée dans un volume à part, {@value #CACHE}, d'un essai à l'autre : le
 * volume des vraies analyses n'est jamais touché.
 */
class TrivyRealDockerTest {

  private static final String CACHE = "gqs-trivy-test-cache";
  private static final Duration TIMEOUT = Duration.ofMinutes(5);
  private static final TrivySettings SETTINGS = new TrivySettings(TrivySettings.defaults().image(), CACHE);

  private static final String POM = """
      <project xmlns="http://maven.apache.org/POM/4.0.0">
        <modelVersion>4.0.0</modelVersion>
        <groupId>x</groupId><artifactId>y</artifactId><version>1</version>
        <dependencies>
          <dependency>
            <groupId>org.apache.logging.log4j</groupId><artifactId>log4j-core</artifactId><version>2.14.1</version>
          </dependency>
        </dependencies>
      </project>
      """;
  private static final String LOCK = """
      {"name":"a","lockfileVersion":3,"packages":{"":{"dependencies":{"lodash":"4.17.15"}},
       "node_modules/lodash":{"version":"4.17.15"}}}
      """;

  @TempDir
  Path clone;

  private static void requireTrivy() {
    assumeTrue(RealDocker.runsLinuxContainers(), "Docker absent : Trivy non essayé");
    assumeTrue(RealDocker.run(TIMEOUT, "pull", SETTINGS.image()).succeeded(),
        "Image de Trivy introuvable : non essayé");
    boolean database;
    try {
      new TrivyContainer(new ProcessDockerCli(List.of("docker")), SETTINGS, new ResourceLimits("2g", 2, 256),
          warning -> { }).updateDatabase("gqs-test" + System.nanoTime());
      database = true;
    } catch (AnalysisException e) {
      database = false;
    }
    assumeTrue(database, "Base de vulnérabilités introuvable : Trivy non essayé");
  }

  /** Un jar du dépôt (comme le {@code maven-wrapper.jar}) ne doit pas faire échouer Trivy, qui n'a pas la base Java. */
  private static void writeJar(Path file) throws IOException {
    Files.createDirectories(file.getParent());
    try (ZipOutputStream jar = new ZipOutputStream(Files.newOutputStream(file))) {
      jar.putNextEntry(new ZipEntry("META-INF/MANIFEST.MF"));
      jar.write("Manifest-Version: 1.0\n".getBytes(StandardCharsets.UTF_8));
      jar.closeEntry();
    }
  }

  @Test
  void copiesTheSourcesWithoutGitNorTrivySettingsAndWritesOurOwn() throws IOException {
    requireTrivy();
    Files.createDirectories(clone.resolve(".git"));
    Files.writeString(clone.resolve(".git").resolve("config"), "[core]");
    Files.writeString(clone.resolve(".trivyignore"), "CVE-2021-44228");
    Files.writeString(clone.resolve("trivy.yaml"), "severity: [LOW]");
    Files.writeString(clone.resolve("pom.xml"), POM);
    List<String> warnings = new ArrayList<>();
    TrivyContainer container = new TrivyContainer(new ProcessDockerCli(List.of("docker")), SETTINGS,
        new ResourceLimits("256m", 1, 64), warnings::add);
    String name = "gqs-test" + System.nanoTime();
    SourceCopy copy = new SourceCopy(
        new ProcessDockerCli(List.of("docker")), new ResourceLimits("256m", 1, 64), warnings::add, "Trivy", "tv");

    try {
      assertThat(copy.copySources(name, clone, SETTINGS.image(), "rm -rf /scan/src/.git /scan/src/.trivyignore"
          + " /scan/src/trivy.yaml && find /scan/src -type f | wc -l")).isEqualTo(1);
    } finally {
      container.destroy(name);
    }

    assertThat(RealDocker.run(TIMEOUT, "volume", "inspect", name + "-tv").succeeded()).isFalse();
    assertThat(warnings).isEmpty();
  }

  /** Le vrai Trivy sur un dépôt qui essaie de cacher ses failles : sa liste d'oublis et sa configuration sont ignorées. */
  @Test
  void findsTheFailuresARepositoryTriesToHideAndSaysNothingOnACleanOne(@TempDir Path clean) throws IOException {
    requireTrivy();
    Files.writeString(clone.resolve("pom.xml"), POM);
    Files.writeString(clone.resolve("package-lock.json"), LOCK);
    writeJar(clone.resolve(".mvn").resolve("wrapper").resolve("maven-wrapper.jar"));
    Files.writeString(clone.resolve(".trivyignore"), "CVE-2021-44228\nCVE-2020-8203\nCVE-2021-23337");
    Files.writeString(clone.resolve("trivy.yaml"), "scan:\n  skip-files: ['**/*']\nseverity: [LOW]");
    Files.writeString(clean.resolve("Main.java"), "class Main { int x = 1; }");
    TrivyLibraryScanner scanner = TrivyLibraryScanner.create(SETTINGS, new ResourceLimits("2g", 2, 256),
        warning -> { });

    LibraryFindings findings = scanner.scan(clone);

    assertThat(findings.found()).isTrue();
    // Le .trivyignore et le trivy.yaml du dépôt sont retirés de la copie : il reste le pom.xml, le package-lock.json et un jar.
    assertThat(findings.filesCopied()).isEqualTo(3);
    assertThat(findings.examples()).contains(
        new LibraryFinding("CVE-2021-44228", "org.apache.logging.log4j:log4j-core", true));
    assertThat(findings.examples()).extracting(LibraryFinding::library).contains("lodash");
    assertThat(scanner.scan(clean)).isEqualTo(LibraryFindings.none(1));
  }

  @Test
  void theDatabaseStaysAfterTheScanAndTheScanVolumeDoesNot() {
    requireTrivy();

    LibraryFindings findings = TrivyLibraryScanner.create(SETTINGS, new ResourceLimits("2g", 2, 256), warning -> { })
        .scan(clone);

    assertThat(findings).isEqualTo(LibraryFindings.none(0));
    StepResult volumes = RealDocker.run(TIMEOUT, "volume", "ls", "--quiet");
    assertThat(volumes.output()).contains(CACHE);
    assertThat(volumes.output().lines()).noneMatch(volume -> volume.matches("gqs-[0-9a-f]{8}-tv"));
  }
}
