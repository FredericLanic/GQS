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

import com.kycox.gqs.core.QueueException;
import com.kycox.gqs.core.QueuedProject;
import com.kycox.gqs.core.analysis.ProcessQueue;
import com.kycox.gqs.core.analysis.QueueListener;
import java.io.IOException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import picocli.CommandLine;

/** Un passage sur la file lancé depuis le terminal : ce qu'il écrit et les étapes qu'il note. */
final class ConsoleQueuePass {

  private final ProcessQueue processQueue;
  private final ConsoleAnalysis analysis;
  private final StepNotes notes;

  ConsoleQueuePass(ProcessQueue processQueue, ConsoleAnalysis analysis, StepNotes notes) {
    this.processQueue = processQueue;
    this.analysis = analysis;
    this.notes = notes;
  }

  /**
   * @param stopped dit si l'arrêt est demandé : plus aucune demande n'est alors prise
   * @param results reçoit une ligne par demande terminée, dès que son résultat est enregistré
   * @return faux si l'utilisateur a interrompu
   */
  boolean run(CommandLine console, BooleanSupplier stopped, Consumer<String> results) throws IOException {
    return processQueue.run(project -> {
      try (var _ = notes.follow(project.id())) {
        return analysis.run(project.url(), project.ref(), false, console);
      }
    }, new Listener(console, results), stopped);
  }

  private record Listener(CommandLine console, Consumer<String> results) implements QueueListener {

    @Override
    public void requestTaken(QueuedProject project) {
      console.getOut().println();
      console.getOut().println("=== " + title(project));
    }

    @Override
    public void repositoryRefused(String reason) {
      console.getErr().println(reason);
    }

    @Override
    public void requestNotReleased(QueuedProject project, QueueException refusal) {
      console.getErr().println(
          "La demande n° " + project.id() + " n'a pas pu être rendue à la file. " + refusal.getMessage());
    }

    @Override
    public void requestConcluded(QueuedProject project, ProcessQueue.Conclusion conclusion) {
      results.accept(title(project) + " : " + summary(conclusion));
    }

    private static String title(QueuedProject project) {
      return "n° " + project.id() + " : " + project.url() + " (" + RepositoryArguments.label(project.ref()) + ")";
    }

    private static String summary(ProcessQueue.Conclusion conclusion) {
      return switch (conclusion) {
        case ProcessQueue.Conclusion.Judged judged -> QualityReportPrinter.label(judged.verdict());
        case ProcessQueue.Conclusion.Failed failed ->
            "échec, " + failed.reason().lines().findFirst().orElse("sans explication");
        case ProcessQueue.Conclusion.Interrupted _ -> "interrompu";
      };
    }
  }
}
