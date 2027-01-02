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

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.ModelAndView;

/**
 * Les erreurs des pages s'affichent dans une page ; celles de l'API restent en JSON ({@link ApiExceptionHandler}), comme
 * un refus décidé avant le choix de la page (405, 406) ou une panne pendant son affichage ({@link ErrorEndpoint}).
 */
@ControllerAdvice(assignableTypes = {PagesController.class, PageActionsController.class, LoginController.class,
    SecondFactorController.class, SignUpController.class, AccountsController.class,
    MyAccountController.class})
@Order(Ordered.HIGHEST_PRECEDENCE)
class PageExceptionHandler {

  @ExceptionHandler
  ModelAndView refused(RuntimeException failure, HttpMethod method) {
    ErrorCode code = FailureCodes.logAndTranslate(failure);
    boolean reading = method.equals(HttpMethod.GET);
    ModelAndView page = new ModelAndView("refusal", code.status());
    page.addObject("message", code.body().message());
    page.addObject("heading", reading ? "Impossible d'afficher cette page" : "Action impossible");
    // Une base illisible peut l'être un instant : la page suivie reprend toute seule. Une action, elle, ne se refait pas ainsi.
    page.addObject("temporary",
        reading && (code == ErrorCode.QUEUE_UNAVAILABLE || code == ErrorCode.ACCOUNTS_UNAVAILABLE));
    return page;
  }
}
