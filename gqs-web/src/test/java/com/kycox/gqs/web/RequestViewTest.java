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
package com.kycox.gqs.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.ListedRequest;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.RequestState;
import com.kycox.gqs.core.TrackedRequest;
import java.time.Instant;
import java.util.Optional;
import java.util.TimeZone;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Les dates affichées dépendent du fuseau du poste : il est fixé ici. */
class RequestViewTest {

  private final TimeZone zone = TimeZone.getDefault();

  @BeforeEach
  void livesInParis() {
    TimeZone.setDefault(TimeZone.getTimeZone("Europe/Paris"));
  }

  @AfterEach
  void goesBackHome() {
    TimeZone.setDefault(zone);
  }

  @Test
  void showsTheTimeOfThisComputer() {
    RequestView view = view(Instant.parse("2026-12-28T23:05:00Z"),
        new RequestState.Failed(Instant.parse("2026-07-01T10:00:00Z"), "Dépôt introuvable"));

    assertThat(view.addedAt()).isEqualTo("29/12/2026 à 00:05");
    assertThat(view.finishedAt()).isEqualTo("01/07/2026 à 12:00");
  }

  @Test
  void keepsTheListWhenADateIsTooFarToBeShown() {
    RequestView view = view(Instant.MAX, new RequestState.Waiting());

    assertThat(view.id()).isEqualTo(7);
    assertThat(view.state()).isEqualTo(StateLabel.UNREADABLE);
  }

  private static RequestView view(Instant addedAt, RequestState state) {
    TrackedRequest request = new TrackedRequest(7, new RepositoryUrl("owner", "repo"), GitRef.DEFAULT_BRANCH, addedAt,
        Optional.empty(), state);
    return RequestView.of(new ListedRequest(7, Optional.of(request)));
  }
}
