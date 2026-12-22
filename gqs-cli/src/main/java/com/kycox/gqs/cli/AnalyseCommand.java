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

import com.kycox.gqs.adapters.verdict.VerdictJson;
import com.kycox.gqs.core.AnalyseRepository;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.AnalysisRequest;
import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.Judgement;
import com.kycox.gqs.core.QualityChecks;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.BuildProject;
import com.kycox.gqs.core.BuildResult;
import com.kycox.gqs.core.BuildStatus;
import com.kycox.gqs.core.BuiltProject;
import com.kycox.gqs.core.BuiltProject;
import com.kycox.gqs.core.CheckResult;
import com.kycox.gqs.core.ClonedRepository;
import com.kycox.gqs.core.DetectionSource;
import com.kycox.gqs.core.FetchedProject;
import com.kycox.gqs.core.ProjectDescription;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.SandboxException;
import com.kycox.gqs.core.LibraryCheck;
import com.kycox.gqs.core.LibraryFindings;
import com.kycox.gqs.core.SecretCheck;
import com.kycox.gqs.core.SecretFindings;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Function;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;

/** {@code gqs analyse <url>} : lit les arguments, appelle le cas d'usage et affiche le résultat. */
@Command(name = "analyse",
    description = "Clone un dépôt GitHub public, le construit et le teste dans un bac à sable, puis le fait analyser par Sonar.")
final class AnalyseCommand implements Callable<Integer> {

  /** Ce qui suffit en général à comprendre un échec. */
  private static final int SHOWN_LINES = 40;
  /** Après Ctrl+C, Git ou Docker peuvent encore tenir un fichier un court instant. */
  private static final int DELETE_ATTEMPTS = 10;
  private static final Duration DELETE_PAUSE = Duration.ofMillis(300);

  private final AnalyseRepository analyseRepository;
  private final BuildProject buildProject;
  private final CodeAnalyser analyser;
  private final SecurityScanners scanners;
  private final WorkingDirectories directories;
  private final Function<Runnable, Interruption> interruptions;
  private final Progress progress;

  @Parameters(paramLabel = "<url>", description = "Adresse du dépôt : https://github.com/auteur/depot")
  private RepositoryUrl url;

  @Option(names = "--ref", paramLabel = "<ref>",
      description = "Branche, étiquette ou commit complet ; la branche par défaut sinon.")
  private GitRef ref = GitRef.DEFAULT_BRANCH;

  @Option(names = "--keep", description = "Garde le dossier du clone au lieu de le supprimer.")
  private boolean keep;

  @Option(names = "--json", paramLabel = "<fichier>",
      description = "Écrit le verdict en JSON dans ce fichier (remplacé s'il existe).")
  private Path jsonFile;

  @Spec
  private CommandSpec spec;

  AnalyseCommand(AnalyseRepository analyseRepository, BuildProject buildProject, CodeAnalyser analyser,
      SecurityScanners scanners, WorkingDirectories directories, Function<Runnable, Interruption> interruptions,
      Progress progress) {
    this.analyseRepository = analyseRepository;
    this.buildProject = buildProject;
    this.analyser = analyser;
    this.scanners = scanners;
    this.directories = directories;
    this.interruptions = interruptions;
    this.progress = progress;
  }

  @Override
  public Integer call() throws IOException {
    // Avant le clone et le build : sans Sonar ni jeton, rien ne sert de travailler plusieurs minutes.
    analyser.checkReady();
    removeStaleJson();
    Path directory = directories.create();
    try (var _ = Cleanup.onExit(() -> release(directory))) {
      FetchedProject fetched = progress.during("Clone : téléchargement du dépôt et détection du projet",
          () -> analyseRepository.analyse(url, ref, directory));
      announce(fetched.repository(), fetched.project());
      return buildAndReport(fetched);
    }
  }

  /** Un ancien verdict ne doit pas survivre à une analyse qui échoue avant d'en produire un autre. */
  private void removeStaleJson() throws IOException {
    if (jsonFile != null) {
      Files.deleteIfExists(jsonFile);
    }
  }

  private int buildAndReport(FetchedProject fetched) {
    PrintWriter err = spec.commandLine().getErr();
    try (Interruption interruption =
        interruptions.apply(() -> err.println("Analyse interrompue : nettoyage en cours."))) {
      try (BuiltProject built = buildProject.build(fetched.repository().directory(), fetched.project())) {
        BuildResult result = built.result();
        if (result.status() != BuildStatus.SUCCEEDED && interruption.happened()) {
          return CommandLine.ExitCode.SOFTWARE;
        }
        int reported = report(result);
        return reported == CommandLine.ExitCode.OK ? analyse(fetched, built) : reported;
      } catch (SandboxException | AnalysisException e) {
        if (interruption.happened()) {
          return CommandLine.ExitCode.SOFTWARE;
        }
        throw e;
      }
    }
  }

  /** Le code de sortie vient du verdict (D37) : 0 si publiable, 1 sinon, y compris si une mesure manque. */
  private int analyse(FetchedProject fetched, BuiltProject built) {
    PrintWriter out = spec.commandLine().getOut();
    ClonedRepository repository = fetched.repository();
    QualityReport report = analyser.analyse(
        new AnalysisRequest(repository.url(), repository.commit(), repository.directory(), built.outputs(),
            fetched.project().webModules()));
    QualityReportPrinter.print(out, report);
    CheckResult secretCheck = secretCheck(repository);
    QualityReportPrinter.printSecrets(out, secretCheck);
    List<CheckResult> checks = new ArrayList<>(QualityChecks.of(report));
    checks.add(secretCheck);
    CheckResult libraryCheck = libraryCheck(repository);
    QualityReportPrinter.printLibraries(out, libraryCheck);
    checks.add(libraryCheck);
    Judgement judgement = new Judgement(checks);
    QualityReportPrinter.printVerdict(out, judgement);
    if (jsonFile != null && !writeJson(repository, judgement, report)) {
      return CommandLine.ExitCode.SOFTWARE;
    }
    return judgement.exitCode();
  }

  /**
   * La recherche de secrets dans le clone figé (D42). Une recherche impossible n'est pas « aucun secret » : le contrôle
   * n'est pas évalué, et le verdict reste incertain.
   */
  private CheckResult secretCheck(ClonedRepository repository) {
    try (var _ = Cleanup.onExit(scanners.secrets()::cancel)) {
      SecretFindings findings = progress.during("Gitleaks : recherche de secrets dans un conteneur de confiance",
          () -> scanners.secrets().scan(repository.directory()));
      return SecretCheck.evaluate(findings);
    } catch (AnalysisException | SandboxException e) {
      return SecretCheck.notEvaluated("recherche impossible : " + e.getMessage());
    }
  }

  /**
   * La recherche de bibliothèques vulnérables dans le clone figé (D43). Une recherche impossible n'est pas « aucune
   * faille » : le contrôle n'est pas évalué, et le verdict reste incertain.
   */
  private CheckResult libraryCheck(ClonedRepository repository) {
    try (var _ = Cleanup.onExit(scanners.libraries()::cancel)) {
      LibraryFindings findings = progress.during(
          "Trivy : recherche de bibliothèques vulnérables dans un conteneur de confiance",
          () -> scanners.libraries().scan(repository.directory()));
      return LibraryCheck.evaluate(findings);
    } catch (AnalysisException | SandboxException e) {
      return LibraryCheck.notEvaluated("recherche impossible : " + e.getMessage());
    }
  }

  /** Un fichier demandé et non écrit est un échec : un lecteur du JSON ne doit pas croire à un ancien fichier. */
  private boolean writeJson(ClonedRepository repository, Judgement judgement, QualityReport report) {
    String json = new VerdictJson().write(repository.url().toString(), repository.commit().value(), judgement,
        report.measures());
    try {
      Files.writeString(jsonFile, json + System.lineSeparator(), StandardCharsets.UTF_8);
      spec.commandLine().getOut().println("Verdict JSON : " + jsonFile);
      return true;
    } catch (IOException e) {
      spec.commandLine().getErr().println("Le fichier JSON n'a pas pu être écrit : " + jsonFile + " (" + e + ")");
      return false;
    }
  }

  private void announce(ClonedRepository repository, ProjectDescription project) {
    PrintWriter out = spec.commandLine().getOut();
    out.println("Dépôt   : " + repository.url());
    out.println("Commit  : " + repository.commit().value());
    out.println("Projet  : Maven, Java " + project.java().version() + " (" + origin(project.javaSource()) + ")"
        + profiles(project));
    out.println("Le build et les tests prennent plusieurs minutes : l'avancement est écrit sur la sortie d'erreur.");
  }

  private static String origin(DetectionSource source) {
    return switch (source) {
      case GQS_YML -> "demandé par gqs.yml";
      case POM -> "lu dans pom.xml";
      case DEFAULT -> "choix par défaut : le dépôt ne l'indique pas";
    };
  }

  private static String profiles(ProjectDescription project) {
    return project.mavenProfiles().isEmpty() ? "" : ", profils " + String.join(", ", project.mavenProfiles());
  }

  private int report(BuildResult result) {
    if (result.status() == BuildStatus.SUCCEEDED) {
      spec.commandLine().getOut().println("Build   : réussi, tests compris");
      return CommandLine.ExitCode.OK;
    }
    PrintWriter err = spec.commandLine().getErr();
    lastLines(result.output()).forEach(err::println);
    err.println("Build   : " + explain(result.status()));
    return CommandLine.ExitCode.SOFTWARE;
  }

  private static List<String> lastLines(String output) {
    List<String> lines = output.lines().toList();
    return lines.subList(Math.max(0, lines.size() - SHOWN_LINES), lines.size());
  }

  private static String explain(BuildStatus failure) {
    return switch (failure) {
      case DEPENDENCIES_FAILED -> "préparation impossible (dépendances ou compilation)";
      case BUILD_FAILED -> "échec du build ou des tests";
      case TIMED_OUT -> "durée maximale dépassée";
      case SUCCEEDED -> "réussi";
    };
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
    spec.commandLine().getErr()
        .println("Avertissement : dossier de travail non supprimé : " + directory + " (" + failure + ")");
  }

  private static void pause() {
    try {
      Thread.sleep(DELETE_PAUSE);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
