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

import java.net.URI;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class RepositoryUrlTest {

  @ParameterizedTest
  @ValueSource(strings = {
      "https://github.com/FredericLanic/ladybug",
      "https://github.com/FredericLanic/ladybug.git",
      "https://github.com/FredericLanic/ladybug/",
      "HTTPS://GitHub.com/FredericLanic/ladybug"
  })
  void readsOwnerAndNameOfAGitHubRepository(String text) {
    RepositoryUrl url = RepositoryUrl.parse(text);

    assertThat(url.owner()).isEqualTo("FredericLanic");
    assertThat(url.name()).isEqualTo("ladybug");
    assertThat(url.cloneUri()).isEqualTo(URI.create("https://github.com/FredericLanic/ladybug.git"));
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {
      "http://github.com/owner/repo",
      "git@github.com:owner/repo.git",
      "ssh://git@github.com/owner/repo",
      "file:///etc/passwd",
      "https://gitlab.com/owner/repo",
      "https://github.com.evil.example/owner/repo",
      "https://token@github.com/owner/repo",
      "https://github.com:8443/owner/repo",
      "https://github.com/owner/repo?ref=main",
      "https://github.com/owner/repo#readme",
      "https://github.com/owner/repo/tree/main",
      "https://github.com/owner",
      "https://github.com/../repo",
      "https://github.com/owner/..",
      "https://github.com/owner/.",
      "https://github.com/owner/...git",
      "https://github.com/owner/re%2e%2e",
      "https://github.com/owner/repo\\..",
      " https://github.com/owner/repo",
      "https://github.com/owner/repo\n"
  })
  void refusesAnythingElse(String text) {
    assertThatThrownBy(() -> RepositoryUrl.parse(text))
        .isInstanceOf(InvalidRepositoryUrlException.class)
        .hasMessageContaining("https://github.com/");
  }
}
