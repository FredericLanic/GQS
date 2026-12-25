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

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.ProjectQueue;
import com.kycox.gqs.core.QueueAddition;
import com.kycox.gqs.core.QueueException;
import com.kycox.gqs.core.RepositoryUrl;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

class AddCommandTest {

  private static final String URL = "https://github.com/owner/repo";

  private final StringWriter out = new StringWriter();
  private final StringWriter err = new StringWriter();
  private final List<String> requests = new ArrayList<>();

  /** {@code gqs ajoute} n'a besoin que de la file : aucun autre branchement n'est appelé. */
  private int run(ProjectQueue queue, String... arguments) {
    CommandLine command = GqsCommand.commandLine(new Adapters(null, null, null, null, null, null, null, null, queue));
    command.setOut(new PrintWriter(out, true)).setErr(new PrintWriter(err, true));
    return command.execute(arguments);
  }

  private ProjectQueue answering(QueueAddition addition) {
    return (RepositoryUrl url, GitRef ref) -> {
      requests.add(url + " " + ref.name());
      return addition;
    };
  }

  @Test
  void addsTheDefaultBranchToTheQueue() {
    int exitCode = run(answering(new QueueAddition(3, false)), "ajoute", URL);

    assertThat(exitCode).isZero();
    assertThat(requests).containsExactly("owner/repo HEAD");
    assertThat(out.toString()).contains("Ajouté à la file : owner/repo (branche par défaut), n° 3");
  }

  @Test
  void saysThatTheRequestWasAlreadyWaiting() {
    int exitCode = run(answering(new QueueAddition(1, true)), "ajoute", URL, "--ref", "main");

    assertThat(exitCode).isZero();
    assertThat(out.toString()).contains("Déjà en attente : owner/repo (main), n° 1");
  }

  @Test
  void refusesAnAddressThatIsNotAGitHubRepository() {
    int exitCode = run(answering(new QueueAddition(1, false)), "ajoute", "https://example.org/owner/repo");

    assertThat(exitCode).isEqualTo(CommandLine.ExitCode.USAGE);
    assertThat(requests).isEmpty();
  }

  @Test
  void reportsAQueueThatCannotBeWritten() {
    ProjectQueue broken = (url, ref) -> {
      throw new QueueException("File d'attente impossible à lire ou à écrire : queue.db", null);
    };

    int exitCode = run(broken, "ajoute", URL);

    assertThat(exitCode).isEqualTo(CommandLine.ExitCode.SOFTWARE);
    assertThat(err.toString()).isEqualToIgnoringNewLines("File d'attente impossible à lire ou à écrire : queue.db");
  }
}
