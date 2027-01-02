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
import com.kycox.gqs.core.analysis.JudgeRepository.Outcome;
import java.io.IOException;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import picocli.CommandLine;

/**
 * Un passage sur la file : juge les demandes une par une jusqu'à la dernière. Un dépôt fautif est noté en échec et le
 * suivant commence ; une panne (Docker, Sonar, réseau) arrête le passage par son exception, et le dépôt en cours est rendu
 * à la file (D47, D61). À lancer sous le verrou d'analyse.
 */
final class QueuePass {

  private final ConsoleAnalysis analysis;
  private final CodeAnalyser analyser;
  private final ProjectQueue queue;
  private final Function<Runnable, Interruption> interruptions;
  private final Runnable leftovers;
  private final StepNotes notes;

  QueuePass(ConsoleAnalysis analysis, CodeAnalyser analyser, ProjectQueue queue,
      Function<Runnable, Interruption> interruptions, Runnable leftovers, StepNotes notes) {
    this.analysis = analysis;
    this.analyser = analyser;
    this.queue = queue;
    this.interruptions = interruptions;
    this.leftovers = leftovers;
    this.notes = notes;
  }

  /**
   * Commence par le ménage de ce que les analyses précédentes ont laissé.
   *
   * @param stopped dit si l'arrêt est demandé : plus aucune demande n'est alors prise
   * @param results reçoit une ligne par demande terminée, dès que son résultat est enregistré
   * @return faux si l'utilisateur a interrompu
   */
  boolean run(CommandLine console, BooleanSupplier stopped, Consumer<String> results) throws IOException {
    leftovers.run();
    while (hasNext()) {
      if (stopped.getAsBoolean()) {
        return false;
      }
      Optional<QueuedProject> taken = queue.takeNext();
      if (taken.isEmpty()) {
        return true;
      }
      QueuedProject project = taken.get();
      console.getOut().println();
      console.getOut().println("=== " + title(project));
      Optional<String> conclusion = process(project, console);
      if (conclusion.isEmpty()) {
        return false;
      }
      results.accept(title(project) + " : " + conclusion.get());
    }
    return true;
  }

  /** Sonar est vérifié avant de prendre une demande : une panne connue ne compte pas comme un essai. */
  private boolean hasNext() {
    if (!queue.hasWaiting()) {
      return false;
    }
    analyser.checkReady();
    return true;
  }

  private static String title(QueuedProject project) {
    return "n° " + project.id() + " : " + project.url() + " (" + RepositoryArguments.label(project.ref()) + ")";
  }

  /** Juge un dépôt. Sans résultat, après une panne ou un Ctrl+C, sa demande est rendue à la file (D61). */
  private Optional<String> process(QueuedProject project, CommandLine console) throws IOException {
    Optional<String> conclusion = Optional.empty();
    try {
      conclusion = judge(project, console);
      return conclusion;
    } finally {
      if (conclusion.isEmpty()) {
        release(project, console);
      }
    }
  }

  /** Une file devenue inaccessible ne doit pas cacher la panne qui a arrêté l'analyse. */
  private void release(QueuedProject project, CommandLine console) {
    try {
      queue.release(project.id());
    } catch (QueueException refusal) {
      console.getErr().println(
          "La demande n° " + project.id() + " n'a pas pu être rendue à la file. " + refusal.getMessage());
    }
  }

  /**
   * Juge un dépôt et enregistre son résultat. Après un Ctrl+C rien n'est enregistré : ce qui échoue alors ne dit rien
   * du dépôt.
   *
   * @return la conclusion, vide si l'utilisateur a interrompu
   */
  private Optional<String> judge(QueuedProject project, CommandLine console) throws IOException {
    try (Interruption interruption = interruptions.apply(() -> { })) {
      Conclusion conclusion = conclude(project, console);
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

  private Conclusion conclude(QueuedProject project, CommandLine console) throws IOException {
    try (var _ = notes.follow(project.id())) {
      return switch (analysis.run(project.url(), project.ref(), false, console)) {
        case Outcome.Judged judged -> () -> verdict(project, judged);
        case Outcome.BuildFailed failed ->
            () -> suspectFailure(project, failed.reason() + " (commit " + failed.commit() + ")");
        case Outcome.Interrupted _ -> () -> "interrompu";
      };
    } catch (RepositoryNotFoundException | RepositoryTooLargeException | RepositoryExtractionException
        | UnknownRefException | ProjectDetectionException refusal) {
      return () -> {
        console.getErr().println(refusal.getMessage());
        return failure(project, refusal.getMessage());
      };
    } catch (RepositoryAnalysisException refusal) {
      return () -> {
        console.getErr().println(refusal.getMessage());
        return suspectFailure(project, refusal.getMessage());
      };
    }
  }

  private String verdict(QueuedProject project, Outcome.Judged judged) {
    Verdict verdict = judged.judgement().verdict();
    if (verdict == Verdict.UNCERTAIN) {
      ensureNoOutage();
    }
    queue.recordVerdict(project.id(), judged.repository().commit(), verdict, judged.report());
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
