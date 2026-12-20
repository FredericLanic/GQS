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

import com.kycox.gqs.core.ClonedRepository;
import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.RepositoryNotFoundException;
import com.kycox.gqs.core.SourceRepository;
import com.kycox.gqs.core.UnknownRefException;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

class GqsCommandTest {

  private static final String URL = "https://github.com/owner/repo";
  private static final CommitSha COMMIT = new CommitSha("b9f40e4b637c21843db7714c10d32a7980e495c2");

  @TempDir
  private Path parent;

  private final StringWriter out = new StringWriter();
  private final StringWriter err = new StringWriter();
  private final List<GitRef> requestedRefs = new ArrayList<>();
  private final List<Path> usedDirectories = new ArrayList<>();

  private final SourceRepository found = (url, ref, directory) -> {
    requestedRefs.add(ref);
    usedDirectories.add(directory);
    return new ClonedRepository(url, COMMIT, directory);
  };

  @Test
  void announcesTheCommitThenRemovesTheClone() {
    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isZero();
    assertThat(out.toString()).contains("owner/repo", COMMIT.value()).doesNotContain("Dossier");
    assertThat(requestedRefs).containsExactly(GitRef.DEFAULT_BRANCH);
    assertThat(usedDirectories).singleElement().satisfies(directory -> assertThat(directory).doesNotExist());
  }

  @Test
  void analysesTheRequestedReference() {
    int exitCode = run(found, "analyse", URL, "--ref", "v1.0");

    assertThat(exitCode).isZero();
    assertThat(requestedRefs).containsExactly(new GitRef("v1.0"));
  }

  @Test
  void keepsTheCloneOnDemandAndSaysWhere() throws IOException {
    int exitCode = run(found, "analyse", URL, "--keep");

    Path directory = usedDirectories.getFirst();
    assertThat(exitCode).isZero();
    assertThat(directory).isDirectory();
    assertThat(out.toString()).contains(directory.toString());
    Files.delete(directory);
  }

  @Test
  void explainsInOneLineThatTheRepositoryDoesNotExist() {
    SourceRepository missing = (url, ref, directory) -> {
      usedDirectories.add(directory);
      throw new RepositoryNotFoundException(url, new IllegalStateException("404"));
    };

    int exitCode = run(missing, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(err.toString().lines()).containsExactly("Dépôt introuvable ou privé : owner/repo");
    assertThat(usedDirectories.getFirst()).doesNotExist();
  }

  @Test
  void explainsThatTheReferenceDoesNotExist() {
    SourceRepository withoutTheRef = (url, ref, directory) -> {
      throw new UnknownRefException(url, ref);
    };

    int exitCode = run(withoutTheRef, "analyse", URL, "--ref", "nowhere");

    assertThat(exitCode).isEqualTo(1);
    assertThat(err.toString()).contains("nowhere");
  }

  @Test
  void keepsTheStackTraceOfAnUnexpectedError() {
    SourceRepository broken = (url, ref, directory) -> {
      throw new IllegalStateException("panne imprévue");
    };

    int exitCode = run(broken, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(err.toString()).contains("panne imprévue", "at com.kycox.gqs.cli");
  }

  @Test
  void refusesAnAddressThatIsNotAGitHubRepository() {
    int exitCode = run(found, "analyse", "file:///etc");

    assertThat(exitCode).isEqualTo(2);
    assertThat(err.toString()).contains("Adresse refusée", "Usage:");
    assertThat(requestedRefs).isEmpty();
  }

  @Test
  void refusesAReferenceThatLooksLikeAnOption() {
    int exitCode = run(found, "analyse", URL, "--ref=--upload-pack");

    assertThat(exitCode).isEqualTo(2);
    assertThat(err.toString()).contains("Référence Git refusée");
  }

  @Test
  void refusesAnUnknownOption() {
    assertThat(run(found, "analyse", URL, "--nope")).isEqualTo(2);
  }

  @Test
  void asksForASubcommand() {
    assertThat(run(found)).isEqualTo(2);
    assertThat(err.toString()).contains("analyse");
  }

  @Test
  void explainsHowToUseTheSubcommand() {
    int exitCode = run(found, "analyse", "--help");

    assertThat(exitCode).isZero();
    assertThat(out.toString()).contains("Affiche cette aide.", "--keep", "--ref");
    assertThat(requestedRefs).isEmpty();
  }

  @Test
  void onlyWarnsWhenTheCloneCannotBeRemoved() throws IOException {
    LocalWorkingDirectories real = new LocalWorkingDirectories(parent);
    WorkingDirectories stubborn = new WorkingDirectories() {
      @Override
      public Path create() throws IOException {
        return real.create();
      }

      @Override
      public void delete(Path directory) throws IOException {
        throw new IOException("fichier occupé");
      }
    };

    int exitCode = run(found, stubborn, "analyse", URL);

    assertThat(exitCode).isZero();
    assertThat(err.toString()).contains("non supprimé", "fichier occupé");
    Files.delete(usedDirectories.getFirst());
  }

  private int run(SourceRepository source, String... arguments) {
    return run(source, new LocalWorkingDirectories(parent), arguments);
  }

  private int run(SourceRepository source, WorkingDirectories directories, String... arguments) {
    CommandLine command = GqsCommand.commandLine(source, directories)
        .setOut(new PrintWriter(out, true))
        .setErr(new PrintWriter(err, true));
    return command.execute(arguments);
  }
}
