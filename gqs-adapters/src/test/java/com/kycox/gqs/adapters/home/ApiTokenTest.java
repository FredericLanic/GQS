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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ApiTokenTest {

  @TempDir
  private Path directory;

  @Test
  void createsATokenAndKeepsIt() throws IOException {
    String created = ApiToken.readOrCreate(file()).value();

    assertThat(created).matches("[A-Za-z0-9_-]{43}");
    assertThat(Files.readString(file())).isEqualTo(created);
    assertThat(ApiToken.readOrCreate(file()).value()).isEqualTo(created);
  }

  @Test
  void createsADifferentTokenEachTime() {
    assertThat(ApiToken.readOrCreate(file()).value())
        .isNotEqualTo(ApiToken.readOrCreate(directory.resolve("other")).value());
  }

  @Test
  @DisabledOnOs(value = OS.WINDOWS, disabledReason = "Windows n'a pas les droits POSIX")
  void letsOnlyItsOwnerReadTheFile() throws IOException {
    ApiToken.readOrCreate(file());

    assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(file()))).isEqualTo("rw-------");
  }

  @Test
  void acceptsAnEndOfLineAddedByAnEditor() throws IOException {
    String created = ApiToken.readOrCreate(file()).value();
    Files.writeString(file(), created + "\r\n");

    assertThat(ApiToken.readOrCreate(file()).value()).isEqualTo(created);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", " \n", "trop-court", "avec un espace au milieu du jeton, assez long"})
  void refusesADamagedFileWithoutRepeatingOrReplacingIt(String content) throws IOException {
    Files.writeString(file(), content);

    assertThatThrownBy(() -> ApiToken.readOrCreate(file()))
        .isInstanceOf(IllegalStateException.class)
        .hasMessage("Jeton de l'API vide ou abîmé : supprimez " + file()
            + ", un nouveau sera créé au prochain démarrage.");
    assertThat(Files.readString(file())).isEqualTo(content);
  }

  @Test
  void refusesAFileThatIsNotUtf8LikeADamagedOne() throws IOException {
    // Ce que laisse, par exemple, une redirection d'un ancien PowerShell.
    Files.write(file(), new byte[] {(byte) 0xFF, (byte) 0xFE});

    assertThatThrownBy(() -> ApiToken.readOrCreate(file())).isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("supprimez " + file());
  }

  @Test
  void saysWhichFileItCannotCreate() {
    Path orphan = directory.resolve("missing").resolve("api.token");

    assertThatThrownBy(() -> ApiToken.readOrCreate(orphan)).isInstanceOf(UncheckedIOException.class)
        .hasMessageContaining("Impossible de créer").hasMessageContaining(orphan.toString());
  }

  @Test
  void doesNotShowItsValueAsText() {
    ApiToken token = ApiToken.readOrCreate(file());

    assertThat(token.toString()).doesNotContain(token.value());
  }

  private Path file() {
    return directory.resolve("api.token");
  }
}
