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

import com.kycox.gqs.cli.AnalysisRun.Outcome;
import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.ProjectDetectionException;
import com.kycox.gqs.core.ProjectQueue;
import com.kycox.gqs.core.QueueException;
import com.kycox.gqs.core.QueuedProject;
import com.kycox.gqs.core.RepositoryAnalysisException;
import com.kycox.gqs.core.RepositoryExtractionException;
import com.kycox.gqs.core.RepositoryNotFoundException;
import com.kycox.gqs.core.RepositoryTooLargeException;
import com.kycox.gqs.core.UnknownRefException;
import com.kycox.gqs.core.Verdict;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Function;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Spec;

/**
 * {@code gqs process} : juge un par un les dépôts de la file, puis s'arrête. Un dépôt fautif est noté en échec et le
 * suivant commence ; une panne (Docker, Sonar, réseau) arrête tout, et le dépôt en cours reste en attente (D47).
 */
@Command(name = "process", description = "Juge un par un les dépôts de la file d'attente, puis s'arrête.")
final class ProcessCommand implements Callable<Integer> {

  private final AnalysisRun analysis;
  private final CodeAnalyser analyser;
  private final ProjectQueue queue;
  private final AnalysisLock lock;
  private final Function<Runnable, Interruption> interruptions;
  private final Runnable leftovers;

  @Spec
  private CommandSpec spec;

  ProcessCommand(AnalysisRun analysis, CodeAnalyser analyser, ProjectQueue queue, AnalysisLock lock,
      Function<Runnable, Interruption> interruptions, Runnable leftovers) {
    this.analysis = analysis;
    this.analyser = analyser;
    this.queue = queue;
    this.lock = lock;
    this.interruptions = interruptions;
    this.leftovers = leftovers;
  }

  @Override
  public Integer call() throws Exception {
    return lock.whileHeld(spec.commandLine().getErr(), this::processAll);
  }

  /** Le code de sortie dit si la file a été traitée, pas si les dépôts sont bons : les verdicts sont dans la file. */
  private int processAll() throws IOException {
    leftovers.run();
    PrintWriter out = spec.commandLine().getOut();
    if (!queue.hasWaiting()) {
      out.println("La file d'attente est vide.");
      return CommandLine.ExitCode.OK;
    }
    List<String> summary = new ArrayList<>();
    try {
      for (Optional<QueuedProject> next = next(); next.isPresent(); next = next()) {
        QueuedProject project = next.get();
        out.println();
        out.println("=== " + title(project));
        Optional<String> conclusion = process(project);
        if (conclusion.isEmpty()) {
          return CommandLine.ExitCode.SOFTWARE;
        }
        summary.add(title(project) + " : " + conclusion.get());
      }
      return CommandLine.ExitCode.OK;
    } finally {
      // Aussi après une panne : ce qui a été jugé avant elle est enregistré.
      printSummary(out, summary);
    }
  }

  private static void printSummary(PrintWriter out, List<String> summary) {
    if (!summary.isEmpty()) {
      out.println();
      out.println("Demandes traitées : " + summary.size());
      summary.forEach(line -> out.println("  " + line));
    }
  }

  /** Sonar est vérifié avant de prendre une demande : une panne connue ne compte pas comme un essai. */
  private Optional<QueuedProject> next() {
    if (!queue.hasWaiting()) {
      return Optional.empty();
    }
    analyser.checkReady();
    return queue.takeNext();
  }

  private static String title(QueuedProject project) {
    return "n° " + project.id() + " : " + project.url() + " (" + RepositoryArguments.label(project.ref()) + ")";
  }

  /** Juge un dépôt. Sans résultat, après une panne ou un Ctrl+C, sa demande est rendue à la file (D61). */
  private Optional<String> process(QueuedProject project) throws IOException {
    Optional<String> conclusion = Optional.empty();
    try {
      conclusion = judge(project);
      return conclusion;
    } finally {
      if (conclusion.isEmpty()) {
        release(project);
      }
    }
  }

  /** Une file devenue inaccessible ne doit pas cacher la panne qui a arrêté l'analyse. */
  private void release(QueuedProject project) {
    try {
      queue.release(project.id());
    } catch (QueueException refusal) {
      spec.commandLine().getErr().println(
          "La demande n° " + project.id() + " n'a pas pu être rendue à la file. " + refusal.getMessage());
    }
  }

  /**
   * Juge un dépôt et enregistre son résultat. Après un Ctrl+C rien n'est enregistré : ce qui échoue alors ne dit rien
   * du dépôt.
   *
   * @return la conclusion, vide si l'utilisateur a interrompu
   */
  private Optional<String> judge(QueuedProject project) throws IOException {
    try (Interruption interruption = interruptions.apply(() -> { })) {
      Conclusion conclusion = conclude(project);
      if (interruption.happened()) {
        return Optional.empty();
      }
      return Optional.of(conclusion.record());
    }
  }

  /** Enregistre un résultat dans la file et le résume. */
  private interface Conclusion {
    String record();
  }

  private Conclusion conclude(QueuedProject project) throws IOException {
    try {
      return switch (analysis.run(project.url(), project.ref(), false, spec.commandLine())) {
        case Outcome.Judged judged -> () -> verdict(project, judged);
        case Outcome.BuildFailed failed ->
            () -> suspectFailure(project, failed.reason() + " (commit " + failed.commit() + ")");
        case Outcome.Interrupted _ -> () -> "interrompu";
      };
    } catch (RepositoryNotFoundException | RepositoryTooLargeException | RepositoryExtractionException
        | UnknownRefException | ProjectDetectionException refusal) {
      return () -> {
        spec.commandLine().getErr().println(refusal.getMessage());
        return failure(project, refusal.getMessage());
      };
    } catch (RepositoryAnalysisException refusal) {
      return () -> {
        spec.commandLine().getErr().println(refusal.getMessage());
        return suspectFailure(project, refusal.getMessage());
      };
    }
  }

  private String verdict(QueuedProject project, Outcome.Judged judged) {
    Verdict verdict = judged.judgement().verdict();
    if (verdict == Verdict.UNCERTAIN) {
      ensureNoOutage();
    }
    queue.recordVerdict(project.id(), judged.repository().commit(), verdict, judged.json());
    return QualityReportPrinter.label(verdict);
  }

  /** Un échec qu'une panne peut aussi expliquer. */
  private String suspectFailure(QueuedProject project, String reason) {
    ensureNoOutage();
    return failure(project, reason);
  }

  /**
   * Sonar tourne dans Docker : s'il ne répond plus, l'un des deux est tombé et le résultat ne dit rien du dépôt. La file
   * s'arrête alors ici, par l'exception de {@code checkReady}.
   */
  private void ensureNoOutage() {
    analyser.checkReady();
  }

  private String failure(QueuedProject project, String reason) {
    queue.recordFailure(project.id(), reason);
    return "échec, " + reason.lines().findFirst().orElse("sans explication");
  }
}
