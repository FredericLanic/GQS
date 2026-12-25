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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class GitRefTest {

  @ParameterizedTest
  @ValueSource(strings = {"main", "develop", "release/1.2", "v1.0.0", "b9f40e4b637c21843db7714c10d32a7980e495c2",
      "x", "_a", "a-b", "a.b", "feature/a_b-c.d"})
  void acceptsBranchesTagsAndCommits(String text) {
    assertThat(new GitRef(text).name()).isEqualTo(text);
  }

  @Test
  void pointsToTheDefaultBranchByName() {
    assertThat(GitRef.DEFAULT_BRANCH.name()).isEqualTo("HEAD");
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"-upload-pack=x", "a..b", "a b", "a;b", "/main", "main/", "-", "a.", ".a", "a-", "main\n",
      "mainé", "a\u0000b", "a//..//b"})
  void refusesDangerousOrMalformedNames(String text) {
    assertThatThrownBy(() -> new GitRef(text)).isInstanceOf(InvalidGitRefException.class);
  }
}
