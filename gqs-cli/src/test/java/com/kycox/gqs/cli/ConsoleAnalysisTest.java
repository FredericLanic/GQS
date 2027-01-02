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
import com.kycox.gqs.core.RepositoryUrl;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

class ConsoleAnalysisTest {

  private final StringWriter out = new StringWriter();
  private final StringWriter err = new StringWriter();
  private final Directories directories = new Directories();

  @Test
  void deletesTheTemporaryDirectory() throws IOException {
    run(false);

    assertThat(directories.deletions).containsExactly(Path.of("temporary"));
    assertThat(out.toString()).doesNotContain("Dossier");
  }

  @Test
  void keepsTheDirectoryAndSaysWhereItIs() throws IOException {
    run(true);

    assertThat(directories.deletions).isEmpty();
    assertThat(out.toString()).contains("Dossier : kept");
  }

  @Test
  void acceptsADirectoryThatIsAlreadyGone() throws IOException {
    directories.refusal = new NoSuchFileException("temporary");

    run(false);

    assertThat(directories.deletions).hasSize(1);
    assertThat(err.toString()).doesNotContain("Avertissement");
  }

  private void run(boolean keep) throws IOException {
    CommandLine console = new CommandLine(new Silent())
        .setOut(new PrintWriter(out, true)).setErr(new PrintWriter(err, true));
    new ConsoleAnalysis(new AnalysisFixture().analysis(), directories)
        .run(RepositoryUrl.parse("https://github.com/owner/repo"), new GitRef("main"), keep, console);
  }

  @CommandLine.Command(name = "silent")
  private static final class Silent {
  }

  private static final class Directories implements WorkingDirectories {

    private final List<Path> deletions = new ArrayList<>();
    private IOException refusal;

    @Override
    public Path createKept() {
      return Path.of("kept");
    }

    @Override
    public Path createTemporary() {
      return Path.of("temporary");
    }

    @Override
    public void delete(Path directory) throws IOException {
      deletions.add(directory);
      if (refusal != null) {
        throw refusal;
      }
    }
  }
}
