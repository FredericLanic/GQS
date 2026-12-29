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

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Optional;
import java.util.concurrent.Callable;
import picocli.CommandLine;

/**
 * Une seule analyse à la fois sur ce poste : elles partagent la base de Trivy et se suivent dans Sonar. Le verrou est
 * celui du système sur un fichier : il disparaît avec le programme, même s'il s'arrête brutalement.
 */
final class AnalysisLock {

  static final String BUSY = "Une autre analyse GQS est en cours sur ce poste : attendez qu'elle finisse.";

  private final Path file;

  AnalysisLock(Path file) {
    this.file = file;
  }

  /** Fait le travail et rend son code de sortie ; si une autre analyse tourne, le dit et ne fait rien. */
  int whileHeld(PrintWriter err, Callable<Integer> work) throws Exception {
    Optional<Integer> exitCode = ifFree(work);
    if (exitCode.isEmpty()) {
      err.println(BUSY);
    }
    return exitCode.orElse(CommandLine.ExitCode.SOFTWARE);
  }

  /**
   * Fait le travail, sauf si une autre analyse tourne.
   *
   * @return le résultat du travail, vide si le verrou était pris
   */
  <T> Optional<T> ifFree(Callable<T> work) throws Exception {
    Files.createDirectories(file.toAbsolutePath().getParent());
    try (FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
      return isAcquiredOn(channel) ? Optional.of(work.call()) : Optional.empty();
    }
  }

  private static boolean isAcquiredOn(FileChannel channel) throws IOException {
    try {
      return channel.tryLock() != null;
    } catch (OverlappingFileLockException heldByThisProgram) {
      return false;
    }
  }
}
