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

import com.kycox.gqs.core.InvalidGitRefException;
import com.kycox.gqs.core.InvalidRepositoryUrlException;
import com.kycox.gqs.core.ProjectQueue;
import com.kycox.gqs.core.QueueFullException;
import com.kycox.gqs.core.QuotaExceededException;
import com.kycox.gqs.core.RequestLookup;
import com.kycox.gqs.core.RequestRemoval;
import com.kycox.gqs.core.Requester;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

/**
 * Les formulaires des pages (D64) : ajouter un dépôt, supprimer une demande en attente. Après une action réussie, le
 * navigateur est envoyé vers une page à lire : la recharger ne refait pas l'action.
 */
@Controller
class PageActionsController {

  private final ProjectQueue queue;
  private final RequestRemoval removals;
  private final RequestLookup requests;

  PageActionsController(ProjectQueue queue, RequestRemoval removals, RequestLookup requests) {
    this.queue = queue;
    this.removals = removals;
    this.requests = requests;
  }

  @PostMapping(PagesController.LIST)
  ModelAndView add(@RequestParam(defaultValue = "") String url, @RequestParam(defaultValue = "") String ref,
      @AuthenticationPrincipal AccountPrincipal account) {
    try {
      Submission submission = Submission.ofForm(url, ref);
      return seeOther(PagesController.LIST + "/" + queue.add(submission.url(), submission.ref(), account.requester()).id());
    } catch (InvalidRepositoryUrlException | InvalidGitRefException | QueueFullException
        | QuotaExceededException | ApiException refusal) {
      return formAgain(FailureCodes.logAndTranslate(refusal), account.requester());
    }
  }

  /** Après confirmation. Un formulaire ne sait pas envoyer {@code DELETE} : l'action est dans l'adresse. */
  @PostMapping(PagesController.DELETION)
  ModelAndView delete(@PathVariable String id, @AuthenticationPrincipal AccountPrincipal account) {
    RemovalRefusal.throwUnlessRemoved(removals.remove(RequestNumber.read(id), account.requester()));
    return seeOther(PagesController.LIST);
  }

  private static ModelAndView seeOther(String path) {
    return new ModelAndView("redirect:" + path, HttpStatus.SEE_OTHER);
  }

  /** L'adresse refusée n'est pas réaffichée : elle peut contenir un jeton. */
  private ModelAndView formAgain(ErrorCode code, Requester requester) {
    ModelAndView page = new ModelAndView("requests", code.status());
    page.addObject("list", RequestListView.find(PageQuery.first(), requests, requester));
    page.addObject("error", code.body().message());
    return page;
  }
}
