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
package com.kycox.gqs.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class TemporaryDirectoriesTest {

  private final TemporaryDirectories directories = new TemporaryDirectories();

  @Test
  void removesAWholeTreeIncludingReadOnlyFiles() throws IOException {
    Path directory = directories.create();
    Path nested = Files.createDirectories(directory.resolve(".git/objects"));
    Path readOnly = Files.writeString(nested.resolve("pack"), "content");
    assertThat(readOnly.toFile().setReadOnly()).isTrue();

    directories.delete(directory);

    assertThat(directory).doesNotExist();
  }

  @Test
  void reportsADirectoryThatCannotBeRead() {
    Path missing = Path.of("dossier-absent");

    assertThatThrownBy(() -> directories.delete(missing)).isInstanceOf(NoSuchFileException.class);
  }
}
