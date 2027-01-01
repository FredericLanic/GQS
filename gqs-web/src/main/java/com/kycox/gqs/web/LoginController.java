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
import com.kycox.gqs.core.login.PasswordLogin;
import com.kycox.gqs.core.login.SecondFactorLogin;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

/** Le premier facteur : le nom et le mot de passe. */
@Controller
class LoginController {

  private static final String VIEW = "login";

  private final PasswordLogin passwords;
  private final SecondFactorLogin secondFactor;
  private final LoginSession session;
  private final LoginPages pages;

  LoginController(PasswordLogin passwords, SecondFactorLogin secondFactor, LoginSession session, LoginPages pages) {
    this.passwords = passwords;
    this.secondFactor = secondFactor;
    this.session = session;
    this.pages = pages;
  }

  @GetMapping(SecurityConfiguration.LOGIN)
  ModelAndView form(@RequestParam(required = false) String expired) {
    ModelAndView page = new ModelAndView(VIEW);
    page.addObject("expired", expired != null);
    return page;
  }

  /** Le nom refusé n'est pas réaffiché : ce peut être le mot de passe saisi au mauvais endroit. */
  @PostMapping(SecurityConfiguration.LOGIN)
  ModelAndView check(@RequestParam(defaultValue = "") String username,
      @RequestParam(defaultValue = "") String password, HttpServletRequest request) {
    char[] typed = password.toCharArray();
    try {
      LoginAnswer<AccountIdentity> answer = passwords.attempt(username, typed);
      if (answer instanceof LoginAnswer.Accepted<AccountIdentity> accepted) {
        return askTheSecondFactor(accepted.value(), request);
      }
      return pages.again(new ModelAndView(VIEW), answer, "Nom ou mot de passe refusé.");
    } finally {
      Arrays.fill(typed, '\0');
    }
  }

  private ModelAndView askTheSecondFactor(AccountIdentity account, HttpServletRequest request) {
    session.awaitSecondFactor(account, request);
    if (secondFactor.isEnrolled(account)) {
      return LoginPages.seeOther(SecondFactorController.CODE);
    }
    secondFactor.startEnrolment(account);
    return LoginPages.seeOther(SecondFactorController.ACTIVATION);
  }
}
