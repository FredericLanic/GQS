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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalWorkingDirectoriesTest {

  @TempDir
  private Path home;

  private LocalWorkingDirectories directories;

  @BeforeEach
  void useAWorkFolderThatDoesNotExistYet() {
    directories = new LocalWorkingDirectories(home.resolve(".gqs/work"));
  }

  @Test
  void createsEachDirectoryUnderItsOwnParent() throws IOException {
    Path first = directories.create();
    Path second = directories.create();

    assertThat(first).isDirectory().hasParent(home.resolve(".gqs/work"));
    assertThat(second).isDirectory().isNotEqualTo(first);
  }

  @Test
  void worksInTheUserHomeByDefault() {
    assertThat(LocalWorkingDirectories.defaultParent())
        .isEqualTo(Path.of(System.getProperty("user.home"), ".gqs", "work"));
  }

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
