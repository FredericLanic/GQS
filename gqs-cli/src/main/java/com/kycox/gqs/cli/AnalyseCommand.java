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

import com.kycox.gqs.core.AnalyseRepository;
import com.kycox.gqs.core.ClonedRepository;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.RepositoryUrl;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/** {@code gqs analyse <url>} : lit les arguments, appelle le cas d'usage et affiche le résultat. */
@Command(name = "analyse",
    description = "Clone un dépôt GitHub public et annonce le commit qui sera jugé.")
final class AnalyseCommand implements Callable<Integer> {

  private final AnalyseRepository analyseRepository;
  private final WorkingDirectories directories;

  @Parameters(paramLabel = "<url>", description = "Adresse du dépôt : https://github.com/auteur/depot")
  private RepositoryUrl url;

  @Option(names = "--ref", paramLabel = "<ref>",
      description = "Branche, étiquette ou commit complet ; la branche par défaut sinon.")
  private GitRef ref = GitRef.DEFAULT_BRANCH;

  @Option(names = "--keep", description = "Garde le dossier du clone au lieu de le supprimer.")
  private boolean keep;

  @Spec
  private CommandSpec spec;

  AnalyseCommand(AnalyseRepository analyseRepository, WorkingDirectories directories) {
    this.analyseRepository = analyseRepository;
    this.directories = directories;
  }

  @Override
  public Integer call() throws IOException {
    Path directory = directories.create();
    try {
      announce(analyseRepository.analyse(url, ref, directory));
    } finally {
      release(directory);
    }
    return CommandLine.ExitCode.OK;
  }

  private void announce(ClonedRepository repository) {
    PrintWriter out = spec.commandLine().getOut();
    out.println("Dépôt   : " + repository.url());
    out.println("Commit  : " + repository.commit().value());
  }

  private void release(Path directory) {
    if (keep) {
      spec.commandLine().getOut().println("Dossier : " + directory);
    } else {
      delete(directory);
    }
  }

  /** Un dossier resté sur le disque ne change pas le résultat de l'analyse : un avertissement suffit. */
  private void delete(Path directory) {
    try {
      directories.delete(directory);
    } catch (IOException e) {
      spec.commandLine().getErr()
          .println("Avertissement : dossier temporaire non supprimé : " + directory + " (" + e + ")");
    }
  }
}
