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

import com.kycox.gqs.adapters.home.GqsHome;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.DosFileAttributes;

/**
 * Dossiers de travail sous un dossier propre à GQS, et non dans le dossier temporaire du système,
 * que d'autres comptes peuvent écrire.
 */
final class LocalWorkingDirectories implements WorkingDirectories {

  private final Path parent;

  LocalWorkingDirectories(Path parent) {
    this.parent = parent;
  }

  /** {@code ~/.gqs/work}, dans le dossier personnel. */
  static Path defaultParent() {
    return GqsHome.directory().resolve("work");
  }

  @Override
  public Path create() throws IOException {
    Files.createDirectories(parent);
    return Files.createTempDirectory(parent, "gqs-");
  }

  /** Les liens symboliques sont supprimés sans être suivis. */
  @Override
  public void delete(Path directory) throws IOException {
    Files.walkFileTree(directory, new SimpleFileVisitor<>() {
      @Override
      public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
        deleteEvenIfReadOnly(file, attributes);
        return FileVisitResult.CONTINUE;
      }

      @Override
      public FileVisitResult postVisitDirectory(Path visited, IOException failure) throws IOException {
        if (failure != null) {
          throw failure;
        }
        Files.delete(visited);
        return FileVisitResult.CONTINUE;
      }
    });
  }

  /** Git écrit ses fichiers en lecture seule, et Windows refuse alors de les supprimer. */
  private static void deleteEvenIfReadOnly(Path file, BasicFileAttributes attributes) throws IOException {
    if (attributes instanceof DosFileAttributes windows && windows.isReadOnly()) {
      Files.setAttribute(file, "dos:readonly", false, LinkOption.NOFOLLOW_LINKS);
    }
    Files.delete(file);
  }
}
