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
package com.kycox.gqs.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class AnalyseRepositoryTest {

  private static final RepositoryUrl URL = RepositoryUrl.parse("https://github.com/owner/repo");
  private static final CommitSha COMMIT = new CommitSha("b9f40e4b637c21843db7714c10d32a7980e495c2");
  private static final Path DIRECTORY = Path.of("work");

  @Test
  void returnsTheExactCommitThatWillBeJudged() {
    SourceRepository source = (url, ref, directory) -> new ClonedRepository(url, COMMIT, directory);

    ClonedRepository cloned = new AnalyseRepository(source).analyse(URL, GitRef.DEFAULT_BRANCH, DIRECTORY);

    assertThat(cloned).isEqualTo(new ClonedRepository(URL, COMMIT, DIRECTORY));
  }

  @Test
  void letsTheCallerKnowThatTheRepositoryDoesNotExist() {
    SourceRepository source = (url, ref, directory) -> {
      throw new RepositoryNotFoundException(url, new IllegalStateException("404"));
    };

    assertThatThrownBy(() -> new AnalyseRepository(source).analyse(URL, GitRef.DEFAULT_BRANCH, DIRECTORY))
        .isInstanceOf(RepositoryFetchException.class)
        .hasMessageContaining("owner/repo")
        .hasCauseInstanceOf(IllegalStateException.class);
  }

  @Test
  void letsTheCallerKnowThatTheReferenceDoesNotExist() {
    SourceRepository source = (url, ref, directory) -> {
      throw new UnknownRefException(url, ref);
    };

    assertThatThrownBy(() -> new AnalyseRepository(source).analyse(URL, new GitRef("nowhere"), DIRECTORY))
        .isInstanceOf(RepositoryFetchException.class)
        .hasMessageContaining("nowhere");
  }
}
