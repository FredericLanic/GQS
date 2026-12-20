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
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class AnalyseRepositoryTest {

  private static final RepositoryUrl URL = RepositoryUrl.parse("https://github.com/owner/repo");
  private static final CommitSha COMMIT = new CommitSha("b9f40e4b637c21843db7714c10d32a7980e495c2");
  private static final Path DIRECTORY = Path.of("work");
  private static final ProjectDescription PROJECT =
      new ProjectDescription(JavaRuntime.JAVA_17, DetectionSource.POM, List.of());
  private static final ProjectDetector DETECTOR = sources -> PROJECT;

  @Test
  void returnsTheExactCommitThatWillBeJudgedAndTheProjectItHolds() {
    SourceRepository source = (url, ref, directory) -> new ClonedRepository(url, COMMIT, directory);

    FetchedProject fetched = new AnalyseRepository(source, DETECTOR).analyse(URL, GitRef.DEFAULT_BRANCH, DIRECTORY);

    assertThat(fetched).isEqualTo(new FetchedProject(new ClonedRepository(URL, COMMIT, DIRECTORY), PROJECT));
  }

  @Test
  void detectsTheProjectInTheClonedDirectory() {
    List<Path> detected = new ArrayList<>();
    SourceRepository source = (url, ref, directory) -> new ClonedRepository(url, COMMIT, directory.resolve("clone"));

    new AnalyseRepository(source, sources -> {
      detected.add(sources);
      return PROJECT;
    }).analyse(URL, GitRef.DEFAULT_BRANCH, DIRECTORY);

    assertThat(detected).containsExactly(DIRECTORY.resolve("clone"));
  }

  @Test
  void letsTheCallerKnowThatTheProjectIsNotSupported() {
    SourceRepository source = (url, ref, directory) -> new ClonedRepository(url, COMMIT, directory);
    ProjectDetector detector = sources -> {
      throw new UnsupportedProjectException("Pas de pom.xml.");
    };

    assertThatThrownBy(() -> new AnalyseRepository(source, detector).analyse(URL, GitRef.DEFAULT_BRANCH, DIRECTORY))
        .isInstanceOf(ProjectDetectionException.class)
        .hasMessage("Pas de pom.xml.");
  }

  @Test
  void letsTheCallerKnowThatTheRepositoryDoesNotExist() {
    SourceRepository source = (url, ref, directory) -> {
      throw new RepositoryNotFoundException(url, new IllegalStateException("404"));
    };

    assertThatThrownBy(() -> new AnalyseRepository(source, DETECTOR).analyse(URL, GitRef.DEFAULT_BRANCH, DIRECTORY))
        .isInstanceOf(RepositoryFetchException.class)
        .hasMessageContaining("owner/repo")
        .hasCauseInstanceOf(IllegalStateException.class);
  }

  @Test
  void letsTheCallerKnowThatTheReferenceDoesNotExist() {
    SourceRepository source = (url, ref, directory) -> {
      throw new UnknownRefException(url, ref);
    };

    assertThatThrownBy(() -> new AnalyseRepository(source, DETECTOR).analyse(URL, new GitRef("nowhere"), DIRECTORY))
        .isInstanceOf(RepositoryFetchException.class)
        .hasMessageContaining("nowhere");
  }
}
