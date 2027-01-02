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
package com.kycox.gqs.core.analysis;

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
import com.kycox.gqs.core.FetchedProject;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.Judgement;
import com.kycox.gqs.core.LibraryCheck;
import com.kycox.gqs.core.QualityChecks;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.SandboxException;
import com.kycox.gqs.core.SecretCheck;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Cas d'usage : juger un dépôt. Le déroulement d'une analyse : clone, build dans le bac à sable, Sonar, contrôles de
 * sécurité, puis verdict. Commun à {@code gqs analyse} et {@code gqs process}, qui font chacun ce qu'ils veulent du
 * résultat.
 */
public final class JudgeRepository {

  private final AnalyseRepository analyseRepository;
  private final BuildProject buildProject;
  private final CodeAnalyser analyser;
  private final SecurityScanners scanners;
  private final VerdictRenderer verdictRenderer;
  private final Function<Runnable, ? extends StopSignal> stopSignals;
  private final StepTracker steps;

  public JudgeRepository(AnalyseRepository analyseRepository, BuildProject buildProject, CodeAnalyser analyser,
      SecurityScanners scanners, VerdictRenderer verdictRenderer, Function<Runnable, ? extends StopSignal> stopSignals,
      StepTracker steps) {
    this.analyseRepository = analyseRepository;
    this.buildProject = buildProject;
    this.analyser = analyser;
    this.scanners = scanners;
    this.verdictRenderer = verdictRenderer;
    this.stopSignals = stopSignals;
    this.steps = steps;
  }

  /** Comment une analyse s'est terminée ; une panne ou un dépôt refusé restent des exceptions. */
  public sealed interface Outcome {

    /** @param report le verdict détaillé, prêt à être écrit */
    record Judged(ClonedRepository repository, Judgement judgement, String report) implements Outcome {
    }

    record BuildFailed(String commit, String reason) implements Outcome {
    }

    record Interrupted() implements Outcome {
    }
  }

  /** @param directory un dossier vide où cloner ; l'appelant le supprime */
  public Outcome judge(RepositoryUrl url, GitRef ref, Path directory, AnalysisListener listener) {
    FetchedProject fetched =
        steps.during(AnalysisStep.CLONE, () -> analyseRepository.analyse(url, ref, directory));
    listener.projectFetched(fetched.repository(), fetched.project());
    return buildAndJudge(fetched, listener);
  }

  private Outcome buildAndJudge(FetchedProject fetched, AnalysisListener listener) {
    try (StopSignal stop = stopSignals.apply(listener::interrupting)) {
      try (BuiltProject built = buildProject.build(fetched.repository().directory(), fetched.project())) {
        BuildResult result = built.result();
        if (result.status() == BuildStatus.SUCCEEDED) {
          listener.buildSucceeded();
          return judgeBuiltProject(fetched, built, listener);
        }
        if (stop.happened()) {
          return new Outcome.Interrupted();
        }
        String reason = explain(result.status());
        listener.buildFailed(result.output(), reason);
        return new Outcome.BuildFailed(fetched.repository().commit().value(), reason);
      } catch (SandboxException | AnalysisException e) {
        if (stop.happened()) {
          return new Outcome.Interrupted();
        }
        throw e;
      }
    }
  }

  /** Sonar, puis les contrôles de sécurité : le verdict se déduit de tous (D37). */
  private Outcome judgeBuiltProject(FetchedProject fetched, BuiltProject built, AnalysisListener listener) {
    ClonedRepository repository = fetched.repository();
    QualityReport report = analyser.analyse(
        new AnalysisRequest(repository.url(), repository.commit(), repository.directory(), built.outputs(),
            fetched.project().webModules()));
    listener.sonarReported(report);
    List<CheckResult> checks = new ArrayList<>(QualityChecks.of(report));
    CheckResult secretCheck = secretCheck(repository);
    listener.secretsChecked(secretCheck);
    checks.add(secretCheck);
    CheckResult libraryCheck = libraryCheck(repository);
    listener.librariesChecked(libraryCheck);
    checks.add(libraryCheck);
    CheckResult codeCheck = codeCheck(built);
    listener.codeSecurityChecked(codeCheck);
    checks.add(codeCheck);
    Judgement judgement = new Judgement(checks);
    listener.judged(judgement);
    String verdict = verdictRenderer.render(repository.url().toString(), repository.commit().value(), judgement,
        report.measures());
    return new Outcome.Judged(repository, judgement, verdict);
  }

  /**
   * La recherche de secrets dans le clone figé (D42). Une recherche impossible n'est pas « aucun secret » : le contrôle
   * n'est pas évalué, et le verdict reste incertain.
   */
  private CheckResult secretCheck(ClonedRepository repository) {
    return search(AnalysisStep.SECRETS, () -> SecretCheck.evaluate(scanners.secrets().scan(repository.directory())),
        SecretCheck::notEvaluated);
  }

  /**
   * La recherche de bibliothèques vulnérables dans le clone figé (D43). Une recherche impossible n'est pas « aucune
   * faille » : le contrôle n'est pas évalué, et le verdict reste incertain.
   */
  private CheckResult libraryCheck(ClonedRepository repository) {
    return search(AnalysisStep.LIBRARIES,
        () -> LibraryCheck.evaluate(scanners.libraries().scan(repository.directory())), LibraryCheck::notEvaluated);
  }

  /**
   * La recherche de problèmes de sécurité dans les classes que le build a produites (D44). Une recherche impossible
   * n'est pas « aucun problème » : le contrôle n'est pas évalué, et le verdict reste incertain.
   */
  private CheckResult codeCheck(BuiltProject built) {
    return search(AnalysisStep.CODE_SECURITY,
        () -> CodeSecurityCheck.evaluate(scanners.code().scan(built.outputs())), CodeSecurityCheck::notEvaluated);
  }

  /** Lance une recherche de sécurité avec son avancement ; si elle ne peut pas se faire, le contrôle n'est pas évalué. */
  private CheckResult search(AnalysisStep step, Supplier<CheckResult> search,
      Function<String, CheckResult> notEvaluated) {
    try {
      return steps.during(step, search);
    } catch (AnalysisException | SandboxException e) {
      return notEvaluated.apply("recherche impossible : " + e.getMessage());
    }
  }

  private static String explain(BuildStatus failure) {
    return switch (failure) {
      case DEPENDENCIES_FAILED -> "préparation impossible (dépendances ou compilation)";
      case BUILD_FAILED -> "échec du build ou des tests";
      case TIMED_OUT -> "durée maximale dépassée";
      case SUCCEEDED -> "réussi";
    };
  }
}
