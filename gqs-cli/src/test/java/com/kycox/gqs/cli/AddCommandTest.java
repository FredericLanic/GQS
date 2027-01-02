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

import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.ProjectQueue;
import com.kycox.gqs.core.QueueAddition;
import com.kycox.gqs.core.QueueException;
import com.kycox.gqs.core.QueuedProject;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.Requester;
import com.kycox.gqs.core.Verdict;
import com.kycox.gqs.core.analysis.SecurityScanners;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

class AddCommandTest {

  private static final String URL = "https://github.com/owner/repo";

  private final StringWriter out = new StringWriter();
  private final StringWriter err = new StringWriter();
  private final List<String> requests = new ArrayList<>();

  /** {@code gqs add} n'a besoin que de la file : aucun autre branchement n'est appelé. */
  private int run(ProjectQueue queue, String... arguments) {
    CommandLine command = GqsCommand.commandLine(new Adapters(null, null, null, null, null, new SecurityScanners(null, null, null), null, null,
        queue, null, null, null, null, null));
    command.setOut(new PrintWriter(out, true)).setErr(new PrintWriter(err, true));
    return command.execute(arguments);
  }

  private ProjectQueue answering(QueueAddition addition) {
    return new AddingQueue((url, ref) -> {
      requests.add(url + " " + ref.name());
      return addition;
    });
  }

  @Test
  void addsTheDefaultBranchToTheQueue() {
    int exitCode = run(answering(new QueueAddition(3, false)), "add", URL);

    assertThat(exitCode).isZero();
    assertThat(requests).containsExactly("owner/repo HEAD");
    assertThat(out.toString()).contains("Ajouté à la file : owner/repo (branche par défaut), n° 3");
  }

  @Test
  void saysThatTheRequestWasAlreadyWaiting() {
    int exitCode = run(answering(new QueueAddition(1, true)), "add", URL, "--ref", "main");

    assertThat(exitCode).isZero();
    assertThat(out.toString()).contains("Déjà en attente : owner/repo (main), n° 1");
  }

  @Test
  void refusesAnAddressThatIsNotAGitHubRepository() {
    int exitCode = run(answering(new QueueAddition(1, false)), "add", "https://example.org/owner/repo");

    assertThat(exitCode).isEqualTo(CommandLine.ExitCode.USAGE);
    assertThat(requests).isEmpty();
  }

  @Test
  void reportsAQueueThatCannotBeWritten() {
    ProjectQueue broken = new AddingQueue((url, ref) -> {
      throw new QueueException("File d'attente impossible à lire ou à écrire : queue.db", null);
    });

    int exitCode = run(broken, "add", URL);

    assertThat(exitCode).isEqualTo(CommandLine.ExitCode.SOFTWARE);
    assertThat(err.toString()).isEqualToIgnoringNewLines("File d'attente impossible à lire ou à écrire : queue.db");
  }

  /** Une file où l'on ne peut qu'ajouter : {@code gqs add} ne doit rien y prendre. */
  private record AddingQueue(BiFunction<RepositoryUrl, GitRef, QueueAddition> addition) implements ProjectQueue {

    @Override
    public QueueAddition add(RepositoryUrl url, GitRef ref, Requester requester) {
      assertThat(requester).isEqualTo(new Requester.ThisComputer());
      return addition.apply(url, ref);
    }

    @Override
    public boolean hasWaiting() {
      throw new UnsupportedOperationException();
    }

    @Override
    public Optional<QueuedProject> takeNext() {
      throw new UnsupportedOperationException();
    }

    @Override
    public void release(long id) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void recordVerdict(long id, CommitSha commit, Verdict verdict, String report) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void recordFailure(long id, String reason) {
      throw new UnsupportedOperationException();
    }
  }
}
