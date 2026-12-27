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

import com.kycox.gqs.core.ProjectQueue;
import com.kycox.gqs.core.QueueAddition;
import com.kycox.gqs.core.RequestLookup;
import com.kycox.gqs.core.TrackedRequest;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.URI;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/** Ajoute un dépôt à la file et dit où en est une demande. Aucune analyse n'est lancée ici. */
@RestController
@RequestMapping(AnalysisController.PATH)
class AnalysisController {

  static final String PATH = "/api/analyses";
  private static final String EXAMPLE = "{\"url\": \"https://github.com/auteur/depot\", \"ref\": \"main\"}";

  private final ProjectQueue queue;
  private final RequestLookup requests;
  private final JsonMapper mapper;

  AnalysisController(ProjectQueue queue, RequestLookup requests, JsonMapper mapper) {
    this.queue = queue;
    this.requests = requests;
    this.mapper = mapper;
  }

  /** Le type JSON est exigé : un formulaire d'un autre site ne peut pas l'envoyer. */
  @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
  // Le corps est lu à la main : Swagger ne le devine pas, il est décrit ici.
  @RequestBody(required = true, content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
      schema = @Schema(type = "object"), examples = @ExampleObject(EXAMPLE)))
  @ApiResponse(responseCode = "201", description = "Demande ajoutée")
  @ApiResponse(responseCode = "200", description = "Demande déjà en attente ou en cours")
  ResponseEntity<AnalysisView> add(HttpServletRequest request) throws IOException {
    Submission submission = Submission.read(request.getInputStream(), mapper);
    QueueAddition addition = queue.add(submission.url(), submission.ref());
    AnalysisView view = view(addition.id());
    return addition.alreadyWaiting()
        ? ResponseEntity.ok(view)
        : ResponseEntity.created(URI.create(PATH + "/" + addition.id())).body(view);
  }

  @GetMapping("/{id}")
  AnalysisView follow(@PathVariable String id) {
    try {
      return view(Long.parseLong(id));
    } catch (NumberFormatException notANumber) {
      throw new ApiException(ErrorCode.NOT_FOUND);
    }
  }

  private AnalysisView view(long id) {
    TrackedRequest found = requests.find(id).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    return AnalysisView.of(found, mapper);
  }
}
