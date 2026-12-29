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
import com.kycox.gqs.core.AnalysisStep;
import com.kycox.gqs.core.BuildProject;
import com.kycox.gqs.core.BuildResult;
import com.kycox.gqs.core.BuildStatus;
import com.kycox.gqs.core.BuiltProject;
import com.kycox.gqs.core.CheckResult;
import com.kycox.gqs.core.ClonedRepository;
import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.CodeSecurityCheck;
import com.kycox.gqs.core.DetectionSource;
import com.kycox.gqs.core.FetchedProject;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.Judgement;
import com.kycox.gqs.core.LibraryCheck;
import com.kycox.gqs.core.ProjectDescription;
import com.kycox.gqs.core.QualityChecks;
import com.kycox.gqs.core.QualityMeasures;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.SandboxException;
import com.kycox.gqs.core.SecretCheck;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import picocli.CommandLine;

/**
 * Le déroulement d'une analyse : clone, build dans le bac à sable, Sonar, contrôles de sécurité, puis verdict. Commun à
 * {@code gqs analyse} et {@code gqs process}, qui font chacun ce qu'ils veulent du résultat.
 */
final class AnalysisRun {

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

  AnalysisRun(AnalyseRepository analyseRepository, BuildProject buildProject, CodeAnalyser analyser,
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

  /** Comment une analyse s'est terminée ; une panne ou un dépôt refusé restent des exceptions. */
  sealed interface Outcome {

    record Judged(ClonedRepository repository, Judgement judgement, QualityMeasures measures) implements Outcome {

      String json() {
        return new VerdictJson().write(repository.url().toString(), repository.commit().value(), judgement, measures);
      }
    }

    record BuildFailed(String commit, String reason) implements Outcome {
    }

    record Interrupted() implements Outcome {
    }
  }

  /**
   * @param keep    garde le dossier du clone au lieu de le supprimer
   * @param console où écrire le rapport et les traces
   */
  Outcome run(RepositoryUrl url, GitRef ref, boolean keep, CommandLine console) throws IOException {
    Path directory = keep ? directories.createKept() : directories.createTemporary();
    try (var _ = Cleanup.onExit(() -> release(directory, keep, console))) {
      FetchedProject fetched = progress.during(AnalysisStep.CLONE, "Clone : téléchargement du dépôt et détection du projet",
          () -> analyseRepository.analyse(url, ref, directory));
      announce(fetched.repository(), fetched.project(), console.getOut());
      return buildAndJudge(fetched, console);
    }
  }

  private Outcome buildAndJudge(FetchedProject fetched, CommandLine console) {
    PrintWriter err = console.getErr();
    try (Interruption interruption =
        interruptions.apply(() -> err.println("Analyse interrompue : nettoyage en cours."))) {
      try (BuiltProject built = buildProject.build(fetched.repository().directory(), fetched.project())) {
        BuildResult result = built.result();
        if (result.status() != BuildStatus.SUCCEEDED && interruption.happened()) {
          return new Outcome.Interrupted();
        }
        report(result, console);
        return result.status() == BuildStatus.SUCCEEDED
            ? judge(fetched, built, console.getOut())
            : new Outcome.BuildFailed(fetched.repository().commit().value(), explain(result.status()));
      } catch (SandboxException | AnalysisException e) {
        if (interruption.happened()) {
          return new Outcome.Interrupted();
        }
        throw e;
      }
    }
  }

  /** Sonar, puis les contrôles de sécurité : le verdict se déduit de tous (D37). */
  private Outcome judge(FetchedProject fetched, BuiltProject built, PrintWriter out) {
    ClonedRepository repository = fetched.repository();
    QualityReport report = analyser.analyse(
        new AnalysisRequest(repository.url(), repository.commit(), repository.directory(), built.outputs(),
            fetched.project().webModules()));
    QualityReportPrinter.print(out, report);
    List<CheckResult> checks = new ArrayList<>(QualityChecks.of(report));
    CheckResult secretCheck = secretCheck(repository);
    QualityReportPrinter.printSecrets(out, secretCheck);
    checks.add(secretCheck);
    CheckResult libraryCheck = libraryCheck(repository);
    QualityReportPrinter.printLibraries(out, libraryCheck);
    checks.add(libraryCheck);
    CheckResult codeCheck = codeCheck(built);
    QualityReportPrinter.printCodeSecurity(out, codeCheck);
    checks.add(codeCheck);
    Judgement judgement = new Judgement(checks);
    QualityReportPrinter.printVerdict(out, judgement);
    return new Outcome.Judged(repository, judgement, report.measures());
  }

  /**
   * La recherche de secrets dans le clone figé (D42). Une recherche impossible n'est pas « aucun secret » : le contrôle
   * n'est pas évalué, et le verdict reste incertain.
   */
  private CheckResult secretCheck(ClonedRepository repository) {
    return search(AnalysisStep.SECRETS, "Gitleaks : recherche de secrets dans un conteneur de confiance",
        scanners.secrets()::cancel, () -> SecretCheck.evaluate(scanners.secrets().scan(repository.directory())),
        SecretCheck::notEvaluated);
  }

  /**
   * La recherche de bibliothèques vulnérables dans le clone figé (D43). Une recherche impossible n'est pas « aucune
   * faille » : le contrôle n'est pas évalué, et le verdict reste incertain.
   */
  private CheckResult libraryCheck(ClonedRepository repository) {
    return search(AnalysisStep.LIBRARIES, "Trivy : recherche de bibliothèques vulnérables dans un conteneur de confiance",
        scanners.libraries()::cancel, () -> LibraryCheck.evaluate(scanners.libraries().scan(repository.directory())),
        LibraryCheck::notEvaluated);
  }

  /**
   * La recherche de problèmes de sécurité dans les classes que le build a produites (D44). Une recherche impossible
   * n'est pas « aucun problème » : le contrôle n'est pas évalué, et le verdict reste incertain.
   */
  private CheckResult codeCheck(BuiltProject built) {
    return search(AnalysisStep.CODE_SECURITY, "SpotBugs : recherche de problèmes de sécurité dans un conteneur de confiance",
        scanners.code()::cancel, () -> CodeSecurityCheck.evaluate(scanners.code().scan(built.outputs())),
        CodeSecurityCheck::notEvaluated);
  }

  /** Lance une recherche de sécurité avec son avancement ; si elle ne peut pas se faire, le contrôle n'est pas évalué. */
  private CheckResult search(AnalysisStep step, String title, Runnable cancel, Supplier<CheckResult> search,
      Function<String, CheckResult> notEvaluated) {
    try (var _ = Cleanup.onExit(cancel)) {
      return progress.during(step, title, search);
    } catch (AnalysisException | SandboxException e) {
      return notEvaluated.apply("recherche impossible : " + e.getMessage());
    }
  }

  private static void announce(ClonedRepository repository, ProjectDescription project, PrintWriter out) {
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

  private static void report(BuildResult result, CommandLine console) {
    if (result.status() == BuildStatus.SUCCEEDED) {
      console.getOut().println("Build   : réussi, tests compris");
      return;
    }
    PrintWriter err = console.getErr();
    lastLines(result.output()).forEach(err::println);
    err.println("Build   : " + explain(result.status()));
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
