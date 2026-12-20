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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.kycox.gqs.core.InvalidProjectConfigurationException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProjectFilesTest {

  @TempDir
  Path sources;

  @TempDir
  Path elsewhere;

  @Test
  void readsAFileOfTheClone() throws IOException {
    Files.writeString(sources.resolve("pom.xml"), "<project/>");

    assertThat(new ProjectFiles(sources).read("pom.xml")).hasValue("<project/>".getBytes());
  }

  @Test
  void readsAFileInAFolder() throws IOException {
    Files.createDirectory(sources.resolve("core"));
    Files.writeString(sources.resolve("core/pom.xml"), "x");

    assertThat(new ProjectFiles(sources).read("core/pom.xml")).isPresent();
  }

  @Test
  void answersNothingForAFileThatDoesNotExist() {
    ProjectFiles files = new ProjectFiles(sources);

    assertThat(files.read("gqs.yml")).isEmpty();
    assertThat(files.exists("gqs.yml")).isFalse();
  }

  @Test
  void refusesAPathThatLeavesTheClone() throws IOException {
    Files.writeString(elsewhere.resolve("secret"), "x");
    ProjectFiles files = new ProjectFiles(sources);
    String outside = "../" + elsewhere.getFileName() + "/secret";

    assertThatThrownBy(() -> files.read(outside))
        .isInstanceOf(InvalidProjectConfigurationException.class)
        .hasMessageContaining("sort du dépôt");
  }

  @Test
  void refusesALinkToAFileOutsideTheClone() throws IOException {
    Path secret = Files.writeString(elsewhere.resolve("secret"), "x");
    link(sources.resolve("gqs.yml"), secret);
    ProjectFiles files = new ProjectFiles(sources);

    assertThat(files.exists("gqs.yml")).isTrue();
    assertThatThrownBy(() -> files.read("gqs.yml"))
        .isInstanceOf(InvalidProjectConfigurationException.class)
        .hasMessageContaining("pas un fichier ordinaire");
  }

  @Test
  void refusesAFileInAFolderThatLinksOutsideTheClone() throws IOException {
    Files.writeString(elsewhere.resolve("pom.xml"), "x");
    link(sources.resolve("module"), elsewhere);
    ProjectFiles files = new ProjectFiles(sources);

    assertThatThrownBy(() -> files.read("module/pom.xml"))
        .isInstanceOf(InvalidProjectConfigurationException.class);
  }

  @Test
  void refusesAFolderInPlaceOfAFile() throws IOException {
    Files.createDirectory(sources.resolve("gqs.yml"));
    ProjectFiles files = new ProjectFiles(sources);

    assertThatThrownBy(() -> files.read("gqs.yml")).isInstanceOf(InvalidProjectConfigurationException.class);
  }

  @Test
  void refusesAFileThatIsTooBig() throws IOException {
    Files.write(sources.resolve("gqs.yml"), new byte[ProjectFiles.MAXIMUM_SIZE + 1]);
    ProjectFiles files = new ProjectFiles(sources);

    assertThatThrownBy(() -> files.read("gqs.yml"))
        .isInstanceOf(InvalidProjectConfigurationException.class)
        .hasMessageContaining("dépasse");
  }

  /** Windows refuse de créer un lien sans droit particulier : le test est alors sauté. */
  private static void link(Path link, Path target) throws IOException {
    try {
      Files.createSymbolicLink(link, target);
    } catch (UnsupportedOperationException | IOException | SecurityException e) {
      assumeTrue(false, "Liens symboliques impossibles ici : " + e);
    }
  }
}
