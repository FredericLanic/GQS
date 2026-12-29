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
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalWorkingDirectoriesTest {

  @TempDir
  private Path home;

  private final List<String> messages = new ArrayList<>();
  private LocalWorkingDirectories directories;

  @BeforeEach
  void useAWorkFolderThatDoesNotExistYet() {
    directories = new LocalWorkingDirectories(home.resolve(".gqs/work"), home.resolve(".gqs/temporary-clones"));
  }

  @Test
  void createsEachDirectoryUnderItsOwnParent() throws IOException {
    Path kept = directories.createKept();
    Path first = directories.createTemporary();
    Path second = directories.createTemporary();

    assertThat(kept).isDirectory().hasParent(home.resolve(".gqs/work"));
    assertThat(first).isDirectory().hasParent(home.resolve(".gqs/temporary-clones"));
    assertThat(second).isDirectory().isNotEqualTo(first);
  }

  @Test
  void worksInTheUserHomeByDefault() throws IOException {
    String userHome = System.getProperty("user.home");
    System.setProperty("user.home", home.toString());
    try {
      directories = LocalWorkingDirectories.inGqsHome();
    } finally {
      System.setProperty("user.home", userHome);
    }

    assertThat(directories.createKept()).hasParent(home.resolve(".gqs/work"));
    assertThat(directories.createTemporary()).hasParent(home.resolve(".gqs/temporary-clones"));
  }

  @Test
  void deletesOnlyTheTemporaryClonesLeftBehind() throws IOException {
    Path kept = directories.createKept();
    Path abandoned = directories.createTemporary();
    Files.writeString(abandoned.resolve("pom.xml"), "content");

    directories.deleteLeftovers(messages::add);
    directories.deleteLeftovers(messages::add);

    assertThat(kept).isDirectory();
    assertThat(abandoned).doesNotExist();
    assertThat(messages).containsExactly("Clones d'une analyse précédente supprimés : 1.");
  }

  @Test
  void goesOnWhenAnOldCloneCannotBeDeleted() throws IOException {
    Path stubborn = directories.createTemporary();
    Path other = directories.createTemporary();
    Path file = Files.writeString(stubborn.resolve("pom.xml"), "content");

    // Un fichier ouvert bloque sa suppression sous Windows ; ailleurs, c'est un dossier sans droit d'écriture.
    try (var _ = new RandomAccessFile(file.toFile(), "rw")) {
      stubborn.toFile().setWritable(false);
      directories.deleteLeftovers(messages::add);
    } finally {
      stubborn.toFile().setWritable(true);
    }

    assertThat(file).exists();
    assertThat(other).doesNotExist();
    assertThat(messages).hasSize(2);
    assertThat(messages.getFirst()).startsWith("Avertissement : ancien clone non supprimé : " + stubborn);
    assertThat(messages.getLast()).isEqualTo("Clones d'une analyse précédente supprimés : 1.");
  }

  @Test
  void deletesNothingWhenNoCloneWasEverMade() {
    directories.deleteLeftovers(messages::add);

    assertThat(messages).isEmpty();
  }

  @Test
  void onlyWarnsWhenTheOldClonesCannotBeListed() throws IOException {
    Files.createDirectories(home.resolve(".gqs"));
    Files.writeString(home.resolve(".gqs/temporary-clones"), "un fichier à la place du dossier");

    directories.deleteLeftovers(messages::add);

    assertThat(messages).singleElement().asString().startsWith("Avertissement : anciens clones illisibles");
  }

  @Test
  void removesAWholeTreeIncludingReadOnlyFiles() throws IOException {
    Path directory = directories.createTemporary();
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
