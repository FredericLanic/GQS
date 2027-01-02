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

import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.analysis.JudgeRepository;
import com.kycox.gqs.core.analysis.JudgeRepository.Outcome;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import picocli.CommandLine;

/** Une analyse lancée depuis le terminal : son dossier de travail, et ce qu'elle écrit. */
final class ConsoleAnalysis {

  /** Après Ctrl+C, Git ou Docker peuvent encore tenir un fichier un court instant. */
  private static final int DELETE_ATTEMPTS = 10;
  private static final Duration DELETE_PAUSE = Duration.ofMillis(300);

  private final JudgeRepository analysis;
  private final WorkingDirectories directories;

  ConsoleAnalysis(JudgeRepository analysis, WorkingDirectories directories) {
    this.analysis = analysis;
    this.directories = directories;
  }

  /**
   * @param keep    garde le dossier du clone au lieu de le supprimer
   * @param console où écrire le rapport et les traces
   */
  Outcome run(RepositoryUrl url, GitRef ref, boolean keep, CommandLine console) throws IOException {
    Path directory = keep ? directories.createKept() : directories.createTemporary();
    try (var _ = Cleanup.onExit(() -> release(directory, keep, console))) {
      return analysis.judge(url, ref, directory, new ConsoleAnalysisListener(console));
    }
  }

  private void release(Path directory, boolean keep, CommandLine console) {
    if (keep) {
      console.getOut().println("Dossier : " + directory);
    } else {
      delete(directory, console.getErr());
    }
  }

  /** Un dossier resté sur le disque ne change pas le résultat de l'analyse : un avertissement suffit. */
  private void delete(Path directory, PrintWriter err) {
    IOException failure = null;
    for (int attempt = 0; attempt < DELETE_ATTEMPTS; attempt++) {
      try {
        directories.delete(directory);
        return;
      } catch (NoSuchFileException e) {
        return;
      } catch (IOException e) {
        failure = e;
        pause();
      }
    }
    err.println("Avertissement : dossier de travail non supprimé : " + directory + " (" + failure + ")");
  }

  private static void pause() {
    try {
      Thread.sleep(DELETE_PAUSE);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
