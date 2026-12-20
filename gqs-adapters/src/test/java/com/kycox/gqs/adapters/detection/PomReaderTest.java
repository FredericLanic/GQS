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

import com.kycox.gqs.core.InvalidProjectConfigurationException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PomReaderTest {

  @TempDir
  Path sources;

  @ParameterizedTest
  @CsvSource({
      "maven.compiler.release, 17, 17",
      "maven.compiler.target, 11, 11",
      "maven.compiler.source, 1.8, 8",
      "java.version, 21, 21"})
  void readsTheJavaFromTheUsualProperties(String property, String value, int expected) throws IOException {
    pom("", "<properties><" + property + ">" + value + "</" + property + "></properties>");

    assertThat(required()).hasValue(expected);
  }

  @Test
  void followsAReferenceToAnotherProperty() throws IOException {
    pom("", "<properties><java.version>25</java.version><maven.compiler.release>${java.version}"
        + "</maven.compiler.release></properties>");

    assertThat(required()).hasValue(25);
  }

  @Test
  void ignoresAReferenceThatLeadsNowhere() throws IOException {
    pom("", "<properties><maven.compiler.release>${unknown}</maven.compiler.release></properties>");

    assertThat(required()).isEmpty();
  }

  @Test
  void ignoresAValueThatIsNotAVersion() throws IOException {
    pom("", "<properties><java.version>latest</java.version></properties>");

    assertThat(required()).isEmpty();
  }

  @Test
  void readsTheConfigurationOfTheCompilerPlugin() throws IOException {
    pom("", "<build><plugins><plugin><artifactId>maven-compiler-plugin</artifactId>"
        + "<configuration><release>17</release></configuration></plugin></plugins></build>");

    assertThat(required()).hasValue(17);
  }

  @Test
  void readsThePluginManagementToo() throws IOException {
    pom("", "<build><pluginManagement><plugins><plugin><artifactId>maven-compiler-plugin</artifactId>"
        + "<configuration><source>11</source><target>11</target></configuration></plugin></plugins>"
        + "</pluginManagement></build>");

    assertThat(required()).hasValue(11);
  }

  @Test
  void ignoresTheConfigurationOfAnotherPlugin() throws IOException {
    pom("", "<build><plugins><plugin><artifactId>maven-surefire-plugin</artifactId>"
        + "<configuration><release>25</release></configuration></plugin></plugins></build>");

    assertThat(required()).isEmpty();
  }

  @Test
  void keepsTheHighestJavaOfTheModules() throws IOException {
    pom("", "<properties><maven.compiler.release>17</maven.compiler.release></properties>"
        + "<modules><module>core</module><module>web</module><module>missing</module></modules>");
    pom("core", "<properties><maven.compiler.release>21</maven.compiler.release></properties>");
    pom("web", "<properties><maven.compiler.release>11</maven.compiler.release></properties>");

    assertThat(required()).hasValue(21);
  }

  @Test
  void givesTheModulesTheValuesOfTheirParent() throws IOException {
    pom("", "<properties><release.level>25</release.level></properties><modules><module>core</module></modules>");
    pom("core", "<properties><maven.compiler.release>${release.level}</maven.compiler.release></properties>");

    assertThat(required()).hasValue(25);
  }

  @Test
  void readsAModuleOnlyOnceEvenWhenTheModulesLoop() throws IOException {
    pom("", "<modules><module>core</module></modules>");
    pom("core", "<properties><java.version>17</java.version></properties><modules><module>..</module></modules>");

    assertThat(required()).hasValue(17);
  }

  @Test
  void refusesAModuleThatLeavesTheClone() throws IOException {
    pom("", "<modules><module>../other</module></modules>");

    assertThatThrownBy(this::required).isInstanceOf(InvalidProjectConfigurationException.class);
  }

  @Test
  void refusesTooManyModules() throws IOException {
    StringBuilder modules = new StringBuilder("<modules>");
    for (int i = 0; i < 201; i++) {
      modules.append("<module>m").append(i).append("</module>");
      pom("m" + i, "");
    }
    pom("", modules.append("</modules>").toString());

    assertThatThrownBy(this::required)
        .isInstanceOf(InvalidProjectConfigurationException.class)
        .hasMessageContaining("200");
  }

  @Test
  void refusesAFileThatIsNotXml() throws IOException {
    Files.writeString(sources.resolve("pom.xml"), "pas du xml <<<");

    assertThatThrownBy(this::required)
        .isInstanceOf(InvalidProjectConfigurationException.class)
        .hasMessage("pom.xml : le fichier n'est pas un XML acceptable.");
  }

  @Test
  void refusesADocumentTypeWithoutReadingTheFileItNames() throws IOException {
    Path secret = Files.writeString(sources.resolve("secret.txt"), "MOT-DE-PASSE");
    Files.writeString(sources.resolve("pom.xml"), "<!DOCTYPE project [<!ENTITY x SYSTEM \""
        + secret.toUri() + "\">]><project><properties><java.version>&x;</java.version></properties></project>");

    assertThatThrownBy(this::required)
        .isInstanceOf(InvalidProjectConfigurationException.class)
        .message().doesNotContain("MOT-DE-PASSE");
  }

  @Test
  void answersNothingWithoutAnyPom() {
    assertThat(required()).isEmpty();
  }

  private OptionalInt required() {
    return new PomReader().requiredJava(new ProjectFiles(sources));
  }

  /** Écrit le {@code pom.xml} d'un dossier (la racine si le nom est vide). */
  private void pom(String directory, String content) throws IOException {
    Path folder = sources.resolve(directory);
    Files.createDirectories(folder);
    Files.writeString(folder.resolve("pom.xml"),
        "<project xmlns=\"http://maven.apache.org/POM/4.0.0\"><modelVersion>4.0.0</modelVersion>" + content
            + "</project>");
  }
}
