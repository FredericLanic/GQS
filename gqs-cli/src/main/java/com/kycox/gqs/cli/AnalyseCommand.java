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

import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.analysis.JudgeRepository.Outcome;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/** {@code gqs analyse <url>} : lit les arguments, lance l'analyse, puis écrit le JSON demandé et le code de sortie. */
@Command(name = "analyse",
    description = "Clone un dépôt GitHub public, le construit et le teste dans un bac à sable, puis le fait analyser par Sonar.")
final class AnalyseCommand implements Callable<Integer> {

  private final ConsoleAnalysis analysis;
  private final CodeAnalyser analyser;
  private final AnalysisLock lock;
  private final Runnable leftovers;

  @Mixin
  private final RepositoryArguments target = new RepositoryArguments();

  @Option(names = "--keep", description = "Garde le dossier du clone au lieu de le supprimer.")
  private boolean keep;

  @Option(names = "--json", paramLabel = "<fichier>",
      description = "Écrit le verdict en JSON dans ce fichier (remplacé s'il existe).")
  private Path jsonFile;

  @Spec
  private CommandSpec spec;

  AnalyseCommand(ConsoleAnalysis analysis, CodeAnalyser analyser, AnalysisLock lock, Runnable leftovers) {
    this.analysis = analysis;
    this.analyser = analyser;
    this.lock = lock;
    this.leftovers = leftovers;
  }

  @Override
  public Integer call() throws Exception {
    return lock.whileHeld(spec.commandLine().getErr(), this::analyse);
  }

  private int analyse() throws IOException {
    leftovers.run();
    // Avant le clone et le build : sans Sonar ni jeton, rien ne sert de travailler plusieurs minutes.
    analyser.checkReady();
    removeStaleJson();
    Outcome outcome = analysis.run(target.url, target.ref, keep, spec.commandLine());
    return outcome instanceof Outcome.Judged judged ? conclude(judged) : CommandLine.ExitCode.SOFTWARE;
  }

  /** Un ancien verdict ne doit pas survivre à une analyse qui échoue avant d'en produire un autre. */
  private void removeStaleJson() throws IOException {
    if (jsonFile != null) {
      Files.deleteIfExists(jsonFile);
    }
  }

  /** Le code de sortie vient du verdict (D37) : 0 si publiable, 1 sinon, y compris si une mesure manque. */
  private int conclude(Outcome.Judged judged) {
    if (jsonFile != null && !writeJson(judged)) {
      return CommandLine.ExitCode.SOFTWARE;
    }
    return judged.judgement().exitCode();
  }

  /** Un fichier demandé et non écrit est un échec : un lecteur du JSON ne doit pas croire à un ancien fichier. */
  private boolean writeJson(Outcome.Judged judged) {
    try {
      Files.writeString(jsonFile, judged.report() + System.lineSeparator(), StandardCharsets.UTF_8);
      spec.commandLine().getOut().println("Verdict JSON : " + jsonFile);
      return true;
    } catch (IOException e) {
      spec.commandLine().getErr().println("Le fichier JSON n'a pas pu être écrit : " + jsonFile + " (" + e + ")");
      return false;
    }
  }
}
