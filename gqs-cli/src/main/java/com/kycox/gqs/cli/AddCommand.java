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

import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.ProjectQueue;
import com.kycox.gqs.core.QueueAddition;
import java.util.concurrent.Callable;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Mixin;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Spec;

/** {@code gqs ajoute <url>} : met un dépôt dans la file d'attente, sans rien télécharger ni analyser. */
@Command(name = "ajoute", description = "Ajoute un dépôt GitHub public à la file d'attente, sans l'analyser.")
final class AddCommand implements Callable<Integer> {

  private final ProjectQueue queue;

  @Mixin
  private final RepositoryArguments target = new RepositoryArguments();

  @Spec
  private CommandSpec spec;

  AddCommand(ProjectQueue queue) {
    this.queue = queue;
  }

  @Override
  public Integer call() {
    QueueAddition addition = queue.add(target.url, target.ref);
    String outcome = addition.alreadyWaiting() ? "Déjà en attente" : "Ajouté à la file";
    spec.commandLine().getOut()
        .println(outcome + " : " + target.url + " (" + label(target.ref) + "), n° " + addition.id());
    return CommandLine.ExitCode.OK;
  }

  private static String label(GitRef ref) {
    return GitRef.DEFAULT_BRANCH.equals(ref) ? "branche par défaut" : ref.name();
  }
}
