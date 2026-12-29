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

import com.kycox.gqs.core.AnalysisStep;
import com.kycox.gqs.core.QueueException;
import com.kycox.gqs.core.StepJournal;
import java.io.PrintWriter;
import java.util.OptionalLong;
import java.util.function.LongConsumer;
import java.util.function.Supplier;

/**
 * Note dans la file les étapes de la demande en cours, pour qui la suit dans les pages web (D66). Sans demande, pour
 * {@code gqs analyse}, rien n'est noté. Une étape impossible à noter n'arrête pas l'analyse : elle n'est qu'une information.
 */
final class StepNotes {

  /** Le suivi d'une demande, à fermer quand son analyse est finie. */
  interface Following extends AutoCloseable {
    @Override
    void close();
  }

  private final StepJournal journal;
  private final Supplier<PrintWriter> err;
  private OptionalLong request = OptionalLong.empty();

  /** @param err lu à chaque message : la sortie d'erreur n'existe qu'une fois la commande assemblée */
  StepNotes(StepJournal journal, Supplier<PrintWriter> err) {
    this.journal = journal;
    this.err = err;
  }

  /** Note les étapes de cette demande jusqu'à la fermeture. */
  Following follow(long requestId) {
    request = OptionalLong.of(requestId);
    return () -> request = OptionalLong.empty();
  }

  void start(AnalysisStep step) {
    note(id -> journal.startStep(id, step));
  }

  void finish() {
    note(journal::finishStep);
  }

  private void note(LongConsumer change) {
    try {
      request.ifPresent(change);
    } catch (QueueException refusal) {
      err.get().println("Avertissement : étape non notée dans la file. " + refusal.getMessage());
    }
  }
}
