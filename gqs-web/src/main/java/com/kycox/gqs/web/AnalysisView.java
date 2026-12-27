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

import com.kycox.gqs.core.RequestState;
import com.kycox.gqs.core.TrackedRequest;
import com.kycox.gqs.core.UnreadableRequestException;
import java.time.Instant;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Une demande telle que l'API la montre. Ce qui n'est pas encore connu vaut {@code null}. */
record AnalysisView(long id, String repository, String ref, String status, Instant addedAt, Instant finishedAt,
    JsonNode report, String failure) {

  static AnalysisView of(TrackedRequest request, JsonMapper mapper) {
    return switch (request.state()) {
      case RequestState.Waiting _ -> view(request, "WAITING", null, null, null);
      case RequestState.Judged judged ->
          view(request, "DONE", judged.finishedAt(), report(request.id(), judged.report(), mapper), null);
      // La première ligne seulement : la suite d'un message d'erreur peut citer le poste.
      case RequestState.Failed failed ->
          view(request, "FAILED", failed.finishedAt(), null, failed.reason().lines().findFirst().orElse(""));
    };
  }

  private static AnalysisView view(TrackedRequest request, String status, Instant finishedAt, JsonNode report,
      String failure) {
    return new AnalysisView(request.id(), request.url().toString(), request.ref().name(), status, request.addedAt(),
        finishedAt, report, failure);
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
