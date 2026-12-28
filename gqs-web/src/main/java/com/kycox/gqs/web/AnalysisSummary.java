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

import com.kycox.gqs.core.ListedRequest;
import com.kycox.gqs.core.TrackedRequest;
import java.time.Instant;

/**
 * Une demande dans la liste : sans le rapport, que donne {@code GET /api/analyses/{id}}. Une demande illisible n'a que
 * son numéro et l'état {@code UNREADABLE}.
 */
record AnalysisSummary(long id, String repository, String ref, String status, String verdict, Instant addedAt,
    Instant startedAt, Instant finishedAt, String failure) {

  static AnalysisSummary of(ListedRequest listed) {
    return listed.request()
        .map(AnalysisSummary::of)
        .orElseGet(() -> unreadable(listed.id()));
  }

  private static AnalysisSummary of(TrackedRequest request) {
    StateDetails state = StateDetails.of(request.state());
    return new AnalysisSummary(request.id(), request.url().toString(), request.ref().name(), state.status(),
        state.verdict(), request.addedAt(), state.startedAt(), state.finishedAt(), state.failure());
  }

  private static AnalysisSummary unreadable(long id) {
    return new AnalysisSummary(id, null, null, StateDetails.UNREADABLE.status(), null, null, null, null, null);
  }
}
