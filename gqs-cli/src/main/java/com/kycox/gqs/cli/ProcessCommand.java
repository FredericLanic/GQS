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

import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.Spec;

/**
 * {@code gqs process} : juge un par un les dépôts de la file, puis s'arrête, ou s'arrête à la première panne (D47). Avec
 * {@code --watch}, attend les demandes suivantes et survit aux pannes (D62).
 */
@Command(name = "process", description = "Juge un par un les dépôts de la file d'attente, puis s'arrête (sauf avec --watch).")
final class ProcessCommand implements Callable<Integer> {

  private final ConsoleQueuePass pass;
  private final ConsoleQueueWatch watch;
  private final AnalysisLock lock;

  @Option(names = "--watch",
      description = "Ne s'arrête pas : attend les demandes suivantes, et réessaie après une panne. Ctrl+C pour arrêter.")
  private boolean watching;

  @Spec
  private CommandSpec spec;

  ProcessCommand(ConsoleQueuePass pass, ConsoleQueueWatch watch, AnalysisLock lock) {
    this.pass = pass;
    this.watch = watch;
    this.lock = lock;
  }

  @Override
  public Integer call() throws Exception {
    return watching ? watch.run(spec.commandLine()) : lock.whileHeld(spec.commandLine().getErr(), this::processAll);
  }

  /** Le code de sortie dit si la file a été traitée, pas si les dépôts sont bons : les verdicts sont dans la file. */
  private int processAll() throws IOException {
    PrintWriter out = spec.commandLine().getOut();
    List<String> summary = new ArrayList<>();
    try {
      if (!pass.run(spec.commandLine(), () -> false, summary::add)) {
        return CommandLine.ExitCode.SOFTWARE;
      }
      if (summary.isEmpty()) {
        out.println("La file d'attente est vide.");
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
}
