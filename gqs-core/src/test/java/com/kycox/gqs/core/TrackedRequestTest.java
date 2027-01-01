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

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TrackedRequestTest {

  private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");
  private static final CommitSha COMMIT = new CommitSha("b9f40e4b637c21843db7714c10d32a7980e495c2");

  @Test
  void keepsWhatTheQueueKnows() {
    RepositoryUrl url = new RepositoryUrl("owner", "repo");

    TrackedRequest request = new TrackedRequest(7, url, GitRef.DEFAULT_BRANCH, NOW, Optional.empty(), new RequestState.Waiting());

    assertThat(request.id()).isEqualTo(7);
    assertThat(request.url()).isEqualTo(url);
    assertThat(request.state()).isEqualTo(new RequestState.Waiting());
  }

  @Test
  void keepsWhatEachStateTells() {
    RequestState.Judged judged = new RequestState.Judged(NOW, COMMIT, Verdict.PUBLISHABLE, "{}");
    RequestState.Failed failed = new RequestState.Failed(NOW, "raison");

    assertThat(judged.report()).isEqualTo("{}");
    assertThat(failed.reason()).isEqualTo("raison");
    assertThat(new RequestState.Running(NOW).startedAt()).isEqualTo(NOW);
  }
}
