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

import com.kycox.gqs.core.login.AccountIdentity;
import com.kycox.gqs.core.login.LoginAnswer;
import com.kycox.gqs.core.login.SecondFactorLogin;
import com.kycox.gqs.core.totp.PendingTotp;
import com.kycox.gqs.core.totp.RecoveryCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

/** Le second facteur : un code, ou à la première connexion l'activation du TOTP. */
@Controller
class SecondFactorController {

  static final String CODE = SecurityConfiguration.LOGIN + "/code";
  static final String ACTIVATION = SecurityConfiguration.LOGIN + "/activate";
  private static final String REFUSED = "Code refusé.";

  private final SecondFactorLogin secondFactor;
  private final LoginSession session;
  private final LoginPages pages;

  SecondFactorController(SecondFactorLogin secondFactor, LoginSession session, LoginPages pages) {
    this.secondFactor = secondFactor;
    this.session = session;
    this.pages = pages;
  }

  @GetMapping(CODE)
  ModelAndView codeForm(HttpServletRequest request) {
    return session.awaiting(request)
        .map(account -> new ModelAndView("code"))
        .orElseGet(SecondFactorController::startAgain);
  }

  @PostMapping(CODE)
  ModelAndView checkCode(@RequestParam(defaultValue = "") String code, HttpServletRequest request,
      HttpServletResponse response) {
    Optional<AccountIdentity> account = session.awaiting(request);
    if (account.isEmpty()) {
      return startAgain();
    }
    LoginAnswer<AccountIdentity> answer = secondFactor.verify(account.get(), code);
    if (answer instanceof LoginAnswer.Accepted) {
      session.signIn(account.get(), request, response);
      return LoginPages.seeOther(PagesController.LIST);
    }
    return pages.again(new ModelAndView("code"), answer, REFUSED);
  }

  @GetMapping(ACTIVATION)
  ModelAndView activationForm(HttpServletRequest request) {
    return session.awaiting(request)
        .map(this::activationPage)
        .orElseGet(SecondFactorController::startAgain);
  }

  /** Les codes de secours sont la réponse même : ils ne sont gardés nulle part pour une page suivante. */
  @PostMapping(ACTIVATION)
  ModelAndView activate(@RequestParam(defaultValue = "") String code, HttpServletRequest request,
      HttpServletResponse response) {
    Optional<AccountIdentity> account = session.awaiting(request);
    if (account.isEmpty()) {
      return startAgain();
    }
    LoginAnswer<List<RecoveryCode>> answer = secondFactor.activate(account.get(), code);
    if (answer instanceof LoginAnswer.Accepted<List<RecoveryCode>> accepted) {
      session.signIn(account.get(), request, response);
      return new ModelAndView("recovery", "codes", accepted.value().stream().map(RecoveryCode::display).toList());
    }
    // Sans secret en attente, le TOTP a été activé entre-temps : un renvoi ne doit pas recevoir un statut de refus.
    return secondFactor.pendingEnrolment(account.get())
        .map(pending -> pages.again(showing(pending), answer, REFUSED))
        .orElseGet(() -> LoginPages.seeOther(CODE));
  }

  /** Sans secret en attente, le TOTP est déjà actif : il ne reste qu'à donner un code. */
  private ModelAndView activationPage(AccountIdentity account) {
    return secondFactor.pendingEnrolment(account)
        .map(SecondFactorController::showing)
        .orElseGet(() -> LoginPages.seeOther(CODE));
  }

  private static ModelAndView showing(PendingTotp pending) {
    ModelAndView page = new ModelAndView("activation");
    page.addObject("qr", QrCode.of(pending.uri()));
    page.addObject("secret", pending.secret().base32());
    return page;
  }

  private static ModelAndView startAgain() {
    return LoginPages.seeOther(SecurityConfiguration.EXPIRED);
  }
}
