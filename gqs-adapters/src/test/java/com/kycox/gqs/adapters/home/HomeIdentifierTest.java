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
package com.kycox.gqs.adapters.home;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class HomeIdentifierTest {

  @TempDir
  private Path directory;

  @Test
  void createsAnIdentifierWithItsFolderAndKeepsIt() throws IOException {
    String created = HomeIdentifier.readOrCreate(file()).orElseThrow();

    assertThat(created).matches("[0-9a-f-]{36}");
    assertThat(Files.readString(file())).isEqualTo(created);
    assertThat(HomeIdentifier.readOrCreate(file())).contains(created);
  }

  @Test
  void givesAnotherIdentifierToAnotherHome() {
    assertThat(HomeIdentifier.readOrCreate(file()))
        .isNotEqualTo(HomeIdentifier.readOrCreate(directory.resolve("other/home.id")));
  }

  @Test
  void acceptsAnEndOfLineAddedByAnEditor() throws IOException {
    String created = HomeIdentifier.readOrCreate(file()).orElseThrow();
    Files.writeString(file(), created + "\r\n");

    assertThat(HomeIdentifier.readOrCreate(file())).contains(created);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " \n", "home", "2f1c0a52-7c1e-4b57-9a43", "2F1C0A52-7C1E-4B57-9A43-0D6E8B1F2A3C"})
  void givesNothingForADamagedFileAndLeavesItAlone(String content) throws IOException {
    Files.createDirectories(file().getParent());
    Files.writeString(file(), content);

    assertThat(HomeIdentifier.readOrCreate(file())).isEmpty();
    assertThat(Files.readString(file())).isEqualTo(content);
  }

  @Test
  void givesNothingForAFileThatIsNotText() throws IOException {
    Files.createDirectories(file().getParent());
    Files.write(file(), new byte[] {(byte) 0xFF, (byte) 0xFE});

    assertThat(HomeIdentifier.readOrCreate(file())).isEmpty();
  }

  @Test
  void givesNothingWhenItCannotBeCreated() throws IOException {
    Files.writeString(directory.resolve(".gqs"), "un fichier à la place du dossier");

    assertThat(HomeIdentifier.readOrCreate(file())).isEmpty();
  }

  private Path file() {
    return directory.resolve(".gqs/home.id");
  }
}
