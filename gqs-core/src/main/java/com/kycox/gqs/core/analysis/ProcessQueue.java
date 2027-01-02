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
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * Cas d'usage : un passage sur la file. Juge les demandes une par une jusqu'à la dernière. Un dépôt fautif est noté en
 * échec et le suivant commence ; une panne (Docker, Sonar, réseau) arrête le passage par son exception, et le dépôt en
 * cours est rendu à la file (D47, D61). À lancer sous le verrou d'analyse.
 */
public final class ProcessQueue {

  private final CodeAnalyser analyser;
  private final ProjectQueue queue;
  private final Function<Runnable, ? extends StopSignal> stopSignals;
  private final Runnable leftovers;

  /** @param leftovers supprime ce que les analyses précédentes ont laissé */
  public ProcessQueue(CodeAnalyser analyser, ProjectQueue queue,
      Function<Runnable, ? extends StopSignal> stopSignals, Runnable leftovers) {
    this.analyser = analyser;
    this.queue = queue;
    this.stopSignals = stopSignals;
    this.leftovers = leftovers;
  }

  /** Comment une demande se termine : un résultat enregistré dans la file, ou une interruption. */
  public sealed interface Conclusion {

    record Judged(Verdict verdict) implements Conclusion {
    }

    record Failed(String reason) implements Conclusion {
    }

    record Interrupted() implements Conclusion {
    }
  }

  /**
   * Commence par le ménage de ce que les analyses précédentes ont laissé.
   *
   * @param stopped dit si l'arrêt est demandé : plus aucune demande n'est alors prise
   * @return faux si l'utilisateur a interrompu
   */
  public boolean run(RequestJudge judge, QueueListener listener, BooleanSupplier stopped) throws IOException {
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
      listener.requestTaken(project);
      Optional<Conclusion> conclusion = process(project, judge, listener);
      if (conclusion.isEmpty()) {
        return false;
      }
      listener.requestConcluded(project, conclusion.get());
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

  /** Juge un dépôt. Sans résultat, après une panne ou un Ctrl+C, sa demande est rendue à la file (D61). */
  private Optional<Conclusion> process(QueuedProject project, RequestJudge judge, QueueListener listener)
      throws IOException {
    Optional<Conclusion> conclusion = Optional.empty();
    try {
      conclusion = judgeAndRecord(project, judge, listener);
      return conclusion;
    } finally {
      if (conclusion.isEmpty()) {
        release(project, listener);
      }
    }
  }

  /** Une file devenue inaccessible ne doit pas cacher la panne qui a arrêté l'analyse. */
  private void release(QueuedProject project, QueueListener listener) {
    try {
      queue.release(project.id());
    } catch (QueueException refusal) {
      listener.requestNotReleased(project, refusal);
    }
  }

  /**
   * Juge un dépôt et enregistre son résultat. Après un Ctrl+C rien n'est enregistré : ce qui échoue alors ne dit rien
   * du dépôt.
   *
   * @return la conclusion, vide si l'utilisateur a interrompu
   */
  private Optional<Conclusion> judgeAndRecord(QueuedProject project, RequestJudge judge, QueueListener listener)
      throws IOException {
    try (StopSignal interruption = stopSignals.apply(() -> { })) {
      PendingRecord pending = conclude(project, judge, listener);
      if (interruption.happened()) {
        return Optional.empty();
      }
      return Optional.of(pending.record());
    }
  }

  /** Ce qui reste à faire d'une demande jugée, si rien n'a été interrompu. */
  private interface PendingRecord {
    Conclusion record();
  }

  private PendingRecord conclude(QueuedProject project, RequestJudge judge, QueueListener listener)
      throws IOException {
    try {
      return switch (judge.judge(project)) {
        case JudgeRepository.Outcome.Judged judged -> () -> verdict(project, judged);
        case JudgeRepository.Outcome.BuildFailed failed ->
            () -> suspectFailure(project, failed.reason() + " (commit " + failed.commit() + ")");
        case JudgeRepository.Outcome.Interrupted _ -> Conclusion.Interrupted::new;
      };
    } catch (RepositoryNotFoundException | RepositoryTooLargeException | RepositoryExtractionException
        | UnknownRefException | ProjectDetectionException refusal) {
      return () -> {
        listener.repositoryRefused(refusal.getMessage());
        return failure(project, refusal.getMessage());
      };
    } catch (RepositoryAnalysisException refusal) {
      return () -> {
        listener.repositoryRefused(refusal.getMessage());
        return suspectFailure(project, refusal.getMessage());
      };
    }
  }

  private Conclusion verdict(QueuedProject project, JudgeRepository.Outcome.Judged judged) {
    Verdict verdict = judged.judgement().verdict();
    if (verdict == Verdict.UNCERTAIN) {
      ensureNoOutage();
    }
    queue.recordVerdict(project.id(), judged.repository().commit(), verdict, judged.report());
    return new Conclusion.Judged(verdict);
  }

  /** Un échec qu'une panne peut aussi expliquer. */
  private Conclusion suspectFailure(QueuedProject project, String reason) {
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

  private Conclusion failure(QueuedProject project, String reason) {
    queue.recordFailure(project.id(), reason);
    return new Conclusion.Failed(reason);
  }
}
