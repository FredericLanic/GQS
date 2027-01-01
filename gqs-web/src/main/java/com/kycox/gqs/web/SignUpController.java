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

import com.kycox.gqs.core.Password;
import com.kycox.gqs.core.Username;
import com.kycox.gqs.core.UsernameTakenException;
import com.kycox.gqs.core.login.AccountIdentity;
import com.kycox.gqs.core.login.SecondFactorLogin;
import com.kycox.gqs.core.login.SignUp;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

/** L'inscription : un nom et un mot de passe, puis l'activation du TOTP comme à une première connexion. */
@Controller
class SignUpController {

  private static final String VIEW = "signup";

  private final SignUp signUp;
  private final SecondFactorLogin secondFactor;
  private final LoginSession session;
  private final LoginPages pages;

  SignUpController(SignUp signUp, SecondFactorLogin secondFactor, LoginSession session, LoginPages pages) {
    this.signUp = signUp;
    this.secondFactor = secondFactor;
    this.session = session;
    this.pages = pages;
  }

  @GetMapping(SecurityConfiguration.SIGN_UP)
  ModelAndView form() {
    return new ModelAndView(VIEW);
  }

  /** Comme à la connexion, le nom saisi n'est pas réaffiché. */
  @PostMapping(SecurityConfiguration.SIGN_UP)
  ModelAndView register(@RequestParam(defaultValue = "") String username,
      @RequestParam(defaultValue = "") String password, @RequestParam(defaultValue = "") String confirmation,
      HttpServletRequest request) {
    char[] typed = password.toCharArray();
    char[] typedAgain = confirmation.toCharArray();
    try {
      if (!Arrays.equals(typed, typedAgain)) {
        return refused(HttpStatus.BAD_REQUEST, "Les deux mots de passe sont différents.");
      }
      return createAccount(username, typed, request);
    } finally {
      Arrays.fill(typed, '\0');
      Arrays.fill(typedAgain, '\0');
    }
  }

  private ModelAndView createAccount(String typedName, char[] typedPassword, HttpServletRequest request) {
    Username username;
    Password chosen;
    try {
      username = new Username(typedName);
      chosen = new Password(typedPassword);
    } catch (IllegalArgumentException refusal) {
      // Les messages de Username et de Password disent la règle, sans répéter la saisie.
      return refused(HttpStatus.BAD_REQUEST, refusal.getMessage());
    }
    try (Password password = chosen) {
      return switch (signUp.register(username, password)) {
        case SignUp.Outcome.Created created -> activateTheSecondFactor(created.account(), request);
        case SignUp.Outcome.Delayed wait ->
            pages.delayed(new ModelAndView(VIEW), wait.until(), "Trop d'inscriptions en ce moment.");
      };
    } catch (UsernameTakenException _) {
      return refused(HttpStatus.CONFLICT, "Ce nom de compte est déjà pris.");
    }
  }

  private ModelAndView activateTheSecondFactor(AccountIdentity account, HttpServletRequest request) {
    session.awaitSecondFactor(account, request);
    secondFactor.startEnrolment(account);
    return LoginPages.seeOther(SecondFactorController.ACTIVATION);
  }

  private static ModelAndView refused(HttpStatus status, String reason) {
    return LoginPages.refused(new ModelAndView(VIEW), status, reason);
  }
}
