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
import com.kycox.gqs.core.RequestLookup;
import com.kycox.gqs.core.RequestState;
import com.kycox.gqs.core.Requester;
import com.kycox.gqs.core.StepProgress;
import com.kycox.gqs.core.TrackedRequest;
import com.kycox.gqs.core.UnreadableRequestException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import tools.jackson.databind.json.JsonMapper;

/** Les pages à lire dans un navigateur (D63). Elles ne reçoivent que la lecture de la file ; {@link PageActionsController} la change. */
@Controller
class PagesController {

  static final String LIST = "/analyses";
  /** À lire, la confirmation ; en envoyant son formulaire, la suppression. */
  static final String DELETION = LIST + "/{id}/delete";

  private final RequestLookup requests;
  private final JsonMapper mapper;

  PagesController(RequestLookup requests, JsonMapper mapper) {
    this.requests = requests;
    this.mapper = mapper;
  }

  @GetMapping("/")
  String home() {
    return "redirect:" + LIST;
  }

  @GetMapping(path = LIST, produces = MediaType.TEXT_HTML_VALUE)
  String list(@RequestParam(defaultValue = PageQuery.DEFAULT_PAGE) String page,
      @AuthenticationPrincipal AccountPrincipal account, Model model) {
    PageQuery query = PageQuery.read(page, PageQuery.DEFAULT_SIZE);
    model.addAttribute("list", RequestListView.find(query, requests, account.requester()));
    return "requests";
  }

  @GetMapping(path = LIST + "/{id}", produces = MediaType.TEXT_HTML_VALUE)
  String follow(@PathVariable String id, @AuthenticationPrincipal AccountPrincipal account, Model model) {
    TrackedRequest request = find(RequestNumber.read(id), account.requester());
    model.addAttribute("request", RequestView.of(request));
    model.addAttribute("steps", steps(request, account.requester()));
    model.addAttribute("workerCommand", WorkerCommand.forThisComputer());
    if (request.state() instanceof RequestState.Judged judged) {
      VerdictReport.read(request.url(), judged, mapper).map(VerdictView::of)
          .ifPresent(verdict -> model.addAttribute("verdict", verdict));
    }
    return "request";
  }

  /** Rien si la demande lue attendait : le worker a pu la prendre depuis, et la page se contredirait. */
  private List<StepView> steps(TrackedRequest request, Requester requester) {
    if (request.state() instanceof RequestState.Waiting) {
      return List.of();
    }
    List<StepProgress> steps = requests.findSteps(request.id(), requester);
    return request.state() instanceof RequestState.Running
        ? StepView.describeRunning(steps, Instant.now())
        : StepView.describeAfterTheResult(steps);
  }

  /** Demande confirmation, sans rien supprimer : c'est le bouton de cette page qui le fait. */
  @GetMapping(path = DELETION, produces = MediaType.TEXT_HTML_VALUE)
  String confirmDeletion(@PathVariable String id, @AuthenticationPrincipal AccountPrincipal account, Model model) {
    RequestView request = RequestView.of(findEvenDamaged(RequestNumber.read(id), account.requester()));
    if (!request.isWaiting() && !request.isUnreadable()) {
      throw new ApiException(ErrorCode.NOT_WAITING);
    }
    model.addAttribute("request", request);
    return "deletion";
  }

  /** Une demande abîmée doit pouvoir être supprimée (D55) : il en reste le numéro. */
  private ListedRequest findEvenDamaged(long id, Requester requester) {
    try {
      return new ListedRequest(id, Optional.of(find(id, requester)));
    } catch (UnreadableRequestException _) {
      return new ListedRequest(id, Optional.empty());
    }
  }

  private TrackedRequest find(long id, Requester requester) {
    return requests.find(id, requester).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
  }
}
