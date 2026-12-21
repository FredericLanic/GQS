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
package com.kycox.gqs.adapters.detection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.core.DetectionSource;
import com.kycox.gqs.core.InvalidProjectConfigurationException;
import com.kycox.gqs.core.JavaRuntime;
import com.kycox.gqs.core.ProjectDescription;
import com.kycox.gqs.core.UnsupportedProjectException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MavenProjectDetectorTest {

  private static final String POM_JAVA_17 =
      "<project><properties><java.version>17</java.version></properties></project>";

  @TempDir
  Path sources;

  @Test
  void takesTheJavaOfThePom() throws IOException {
    write("pom.xml", POM_JAVA_17);

    assertThat(detect()).isEqualTo(new ProjectDescription(JavaRuntime.JAVA_17, DetectionSource.POM, List.of()));
  }

  @Test
  void roundsTheJavaUpToASupportedOne() throws IOException {
    write("pom.xml", "<project><properties><java.version>1.8</java.version></properties></project>");

    assertThat(detect().java()).isEqualTo(JavaRuntime.JAVA_17);
  }

  @Test
  void prefersGqsYmlToThePom() throws IOException {
    write("pom.xml", POM_JAVA_17);
    write("gqs.yml", "java: 25\nmaven:\n  profiles: [ci]\n");

    assertThat(detect())
        .isEqualTo(new ProjectDescription(JavaRuntime.JAVA_25, DetectionSource.GQS_YML, List.of("ci")));
  }

  @Test
  void usesTheDefaultWhenNothingSaysWhichJava() throws IOException {
    write("pom.xml", "<project/>");

    assertThat(detect()).isEqualTo(new ProjectDescription(JavaRuntime.DEFAULT, DetectionSource.DEFAULT, List.of()));
  }

  @Test
  void keepsTheProfilesWhenOnlyThePomSaysWhichJava() throws IOException {
    write("pom.xml", POM_JAVA_17);
    write("gqs.yml", "maven:\n  profiles: [ci]\n");

    assertThat(detect())
        .isEqualTo(new ProjectDescription(JavaRuntime.JAVA_17, DetectionSource.POM, List.of("ci")));
  }

  @Test
  void keepsTheProfilesWhenNothingSaysWhichJava() throws IOException {
    write("pom.xml", "<project/>");
    write("gqs.yml", "maven:\n  profiles: [ci]\n");

    assertThat(detect())
        .isEqualTo(new ProjectDescription(JavaRuntime.DEFAULT, DetectionSource.DEFAULT, List.of("ci")));
  }

  @Test
  void refusesAJavaThatIsTooRecent() throws IOException {
    write("pom.xml", "<project/>");
    write("gqs.yml", "java: 99");

    assertThatThrownBy(this::detect).isInstanceOf(UnsupportedProjectException.class).hasMessageContaining("Java 99");
  }

  @Test
  void refusesAProfileThatCouldChangeTheMavenCommand() throws IOException {
    write("pom.xml", "<project/>");
    write("gqs.yml", "maven:\n  profiles: ['-DskipTests']\n");

    assertThatThrownBy(this::detect).isInstanceOf(InvalidProjectConfigurationException.class);
  }

  @ParameterizedTest
  @ValueSource(strings = {"build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts"})
  void explainsThatGradleIsNotSupported(String file) throws IOException {
    write(file, "");

    assertThatThrownBy(this::detect)
        .isInstanceOf(UnsupportedProjectException.class)
        .hasMessageContaining("Gradle");
  }

  @Test
  void explainsThatOnlyMavenIsSupported() throws IOException {
    write("package.json", "{}");

    assertThatThrownBy(this::detect)
        .isInstanceOf(UnsupportedProjectException.class)
        .hasMessageContaining("Aucun pom.xml");
  }

  @Test
  void findsTheMavenModulesThatHoldTypeScript() throws IOException {
    write("pom.xml", "<project><modules><module>core</module><module>modules/web</module></modules></project>");
    write("core/pom.xml", "<project/>");
    write("modules/web/pom.xml", "<project/>");
    write("modules/web/package.json", "{}");
    write("modules/web/tsconfig.json", "{}");

    assertThat(detect().webModules()).containsExactly("modules/web");
  }

  @Test
  void countsTheRootAsAWebModuleWhenItHoldsBothFiles() throws IOException {
    write("pom.xml", "<project/>");
    write("package.json", "{}");
    write("tsconfig.json", "{}");

    assertThat(detect().webModules()).containsExactly(".");
  }

  @Test
  void ignoresAModuleWithOnlyOneOfTheTwoFilesOrAFolderThePomDoesNotDeclare() throws IOException {
    write("pom.xml", "<project><modules><module>half</module></modules></project>");
    write("half/pom.xml", "<project/>");
    write("half/package.json", "{}");
    write("stray/package.json", "{}");
    write("stray/tsconfig.json", "{}");

    assertThat(detect().webModules()).isEmpty();
  }

  @Test
  void leavesAsideAModuleWhoseFolderNameIsNotSafe() throws IOException {
    write("pom.xml", "<project><modules><module>my web</module></modules></project>");
    write("my web/pom.xml", "<project/>");
    write("my web/package.json", "{}");
    write("my web/tsconfig.json", "{}");

    assertThat(detect().webModules()).isEmpty();
  }

  @Test
  void neverReadsThePackageNorTheTsconfig() throws IOException {
    write("pom.xml", "<project/>");
    Files.write(sources.resolve("package.json"), new byte[ProjectFiles.MAXIMUM_SIZE + 1]);
    write("tsconfig.json", "pas du json");

    assertThat(detect().webModules()).containsExactly(".");
  }

  private ProjectDescription detect() {
    return new MavenProjectDetector().detect(sources);
  }

  private void write(String name, String content) throws IOException {
    Path file = sources.resolve(name);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
  }
}
