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
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.DosFileAttributes;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Dossiers de travail sous un dossier propre à GQS, et non dans le dossier temporaire du système,
 * que d'autres comptes peuvent écrire.
 */
final class LocalWorkingDirectories implements WorkingDirectories {

  private final Path kept;
  private final Path temporary;

  /**
   * @param kept      les clones que l'utilisateur veut garder ({@code --keep}) : GQS n'y supprime jamais rien de lui-même
   * @param temporary les autres clones : tout ce qui y reste sans analyse en cours est à supprimer
   */
  LocalWorkingDirectories(Path kept, Path temporary) {
    this.kept = kept;
    this.temporary = temporary;
  }

  /** {@code ~/.gqs/work} et {@code ~/.gqs/temporary-clones}, dans le dossier personnel. */
  static LocalWorkingDirectories inGqsHome() {
    return new LocalWorkingDirectories(GqsHome.directory().resolve("work"),
        GqsHome.directory().resolve("temporary-clones"));
  }

  @Override
  public Path createKept() throws IOException {
    return createUnder(kept);
  }

  @Override
  public Path createTemporary() throws IOException {
    return createUnder(temporary);
  }

  private static Path createUnder(Path parent) throws IOException {
    Files.createDirectories(parent);
    return Files.createTempDirectory(parent, "gqs-");
  }

  /**
   * Supprime les clones restés d'une analyse précédente. À lancer sous le verrou d'analyse : aucun autre GQS n'utilise
   * alors ce dossier. Un clone qui résiste n'empêche pas de travailler.
   *
   * @param messages reçoit ce qui a été supprimé, et ce qui n'a pas pu l'être
   */
  void deleteLeftovers(Consumer<String> messages) {
    int deleted = 0;
    for (Path leftover : leftovers(messages)) {
      try {
        delete(leftover);
        deleted++;
      } catch (IOException e) {
        messages.accept("Avertissement : ancien clone non supprimé : " + leftover + " (" + e + ")");
      }
    }
    if (deleted > 0) {
      messages.accept("Clones d'une analyse précédente supprimés : " + deleted + ".");
    }
  }

  private List<Path> leftovers(Consumer<String> messages) {
    if (Files.notExists(temporary)) {
      return List.of();
    }
    try (Stream<Path> children = Files.list(temporary)) {
      return children.toList();
    } catch (IOException | UncheckedIOException e) {
      // La deuxième vient du parcours lui-même, si la lecture du dossier échoue en route.
      messages.accept("Avertissement : anciens clones illisibles : " + temporary + " (" + e + ")");
      return List.of();
    }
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
