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

import com.kycox.gqs.core.TrackedRequest;
import com.kycox.gqs.core.UnreadableRequestException;
import java.time.Instant;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Une demande telle que l'API la montre. Ce qui n'est pas connu vaut {@code null} ; {@code startedAt}
 * n'est donné que pendant l'analyse. */
record AnalysisView(long id, String repository, String ref, String status, Instant addedAt, Instant startedAt,
    Instant finishedAt, JsonNode report, String failure) {

  static AnalysisView of(TrackedRequest request, JsonMapper mapper) {
    StateDetails state = StateDetails.of(request.state());
    JsonNode report = state.report() == null ? null : report(request.id(), state.report(), mapper);
    return new AnalysisView(request.id(), request.url().toString(), request.ref().name(), state.status(),
        request.addedAt(), state.startedAt(), state.finishedAt(), report, state.failure());
  }

  /** Le rapport vient d'un fichier que l'on a pu modifier : il n'est renvoyé que si c'est bien un objet JSON. */
  private static JsonNode report(long id, String report, JsonMapper mapper) {
    String message = "Le rapport de la demande n° " + id + " n'est pas un objet JSON.";
    try {
      JsonNode json = mapper.readTree(report);
      if (json.isObject()) {
        return json;
      }
      throw new UnreadableRequestException(message, null);
    } catch (JacksonException refusal) {
      throw new UnreadableRequestException(message, refusal);
    }
  }
}
