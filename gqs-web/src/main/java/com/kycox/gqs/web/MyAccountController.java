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
import com.kycox.gqs.core.login.AccountIdentity;
import com.kycox.gqs.core.login.ChangePassword;
import com.kycox.gqs.core.login.LoginAnswer;
import com.kycox.gqs.core.login.Reauthentication;
import com.kycox.gqs.core.login.SecondFactorLogin;
import com.kycox.gqs.core.totp.PendingTotp;
import com.kycox.gqs.core.totp.RecoveryCode;
import com.kycox.gqs.core.totp.TotpRenewal;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Arrays;
import java.util.Optional;
import java.util.OptionalLong;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

/**
 * Ce qu'un compte change lui-même : son mot de passe, son téléphone, ses codes de secours. Chaque changement redemande
 * le mot de passe et un code, et ferme les autres sessions du compte.
 */
@Controller
class MyAccountController {

  static final String PAGE = "/account";
  static final String PHONE = PAGE + "/phone";
  static final String PHONE_CONFIRMATION = PHONE + "/confirm";
  private static final String VIEW = "account";
  private static final String PHONE_VIEW = "phone";
  private static final String REFUSED = "Mot de passe ou code refusé.";

  private final Reauthentication reauthentication;
  private final ChangePassword passwords;
  private final TotpRenewal renewal;
  private final SecondFactorLogin secondFactor;
  private final LoginSession session;
  private final LoginPages pages;

  MyAccountController(Reauthentication reauthentication, ChangePassword passwords, TotpRenewal renewal,
      SecondFactorLogin secondFactor, LoginSession session, LoginPages pages) {
    this.reauthentication = reauthentication;
    this.passwords = passwords;
    this.renewal = renewal;
    this.secondFactor = secondFactor;
    this.session = session;
    this.pages = pages;
  }

  @GetMapping(path = PAGE, produces = MediaType.TEXT_HTML_VALUE)
  ModelAndView showAccount(@RequestParam(required = false) String done) {
    ModelAndView page = new ModelAndView(VIEW);
    page.addObject("done", done);
    return page;
  }

  /** Le nouveau mot de passe est vérifié avant l'identité : un refus ne consomme pas de code. */
  @PostMapping(PAGE + "/password")
  ModelAndView changePassword(@RequestParam(defaultValue = "") String password,
      @RequestParam(defaultValue = "") String code, @RequestParam(defaultValue = "") String newPassword,
      @RequestParam(defaultValue = "") String confirmation, @AuthenticationPrincipal AccountPrincipal account,
      HttpServletRequest request) {
    if (!newPassword.equals(confirmation)) {
      return refused(HttpStatus.BAD_REQUEST, "Les deux nouveaux mots de passe sont différents.");
    }
    char[] typed = newPassword.toCharArray();
    try {
      Password chosen;
      try {
        chosen = new Password(typed);
      } catch (IllegalArgumentException refusal) {
        return refused(HttpStatus.BAD_REQUEST, refusal.getMessage());
      }
      try (chosen) {
        AccountIdentity signedIn = session.signedIn(account, request);
        return refusalUnlessIdentified(signedIn, password, code)
            .orElseGet(() -> change(signedIn, chosen, request));
      }
    } finally {
      Arrays.fill(typed, '\0');
    }
  }

  @PostMapping(PHONE)
  ModelAndView changePhone(@RequestParam(defaultValue = "") String password,
      @RequestParam(defaultValue = "") String code, @AuthenticationPrincipal AccountPrincipal account,
      HttpServletRequest request) {
    AccountIdentity signedIn = session.signedIn(account, request);
    return refusalUnlessIdentified(signedIn, password, code).orElseGet(() -> {
      OptionalLong replacement = renewal.start(signedIn.id());
      if (replacement.isEmpty()) {
        return LoginPages.seeOther(SecurityConfiguration.EXPIRED);
      }
      session.startPhoneChange(replacement.getAsLong(), request);
      return LoginPages.seeOther(PHONE_CONFIRMATION);
    });
  }

  @GetMapping(path = PHONE_CONFIRMATION, produces = MediaType.TEXT_HTML_VALUE)
  ModelAndView newPhone(@AuthenticationPrincipal AccountPrincipal account, HttpServletRequest request) {
    return pendingPhone(session.signedIn(account, request), session.phoneChange(request))
        .map(MyAccountController::showing)
        .orElseGet(MyAccountController::phoneChangeOver);
  }

  @PostMapping(PHONE_CONFIRMATION)
  ModelAndView confirmPhone(@RequestParam(defaultValue = "") String code,
      @AuthenticationPrincipal AccountPrincipal account, HttpServletRequest request) {
    AccountIdentity signedIn = session.signedIn(account, request);
    // Lue une seule fois : le délai peut passer, ou un double envoi finir le changement, entre deux lectures.
    OptionalLong replacement = session.phoneChange(request);
    Optional<PendingTotp> pending = pendingPhone(signedIn, replacement);
    if (pending.isEmpty()) {
      return phoneChangeOver();
    }
    LoginAnswer<Long> answer = secondFactor.changePhone(signedIn, replacement.getAsLong(), code);
    if (answer instanceof LoginAnswer.Accepted<Long> accepted) {
      session.endPhoneChange(request);
      session.keep(signedIn.id(), accepted.value(), request);
      return LoginPages.seeOther(PAGE + "?done=phone");
    }
    return pages.again(showing(pending.get()), answer, "Code refusé.");
  }

  /** Les codes sont la réponse même : ils ne sont gardés nulle part pour une page suivante. */
  @PostMapping(PAGE + "/recovery-codes")
  ModelAndView renewRecoveryCodes(@RequestParam(defaultValue = "") String password,
      @RequestParam(defaultValue = "") String code, @AuthenticationPrincipal AccountPrincipal account,
      HttpServletRequest request) {
    AccountIdentity signedIn = session.signedIn(account, request);
    return refusalUnlessIdentified(signedIn, password, code)
        .orElseGet(() -> renewal.renewRecoveryCodes(signedIn.id(), signedIn.sessionVersion())
            .map(renewed -> {
              session.keep(signedIn.id(), renewed.sessionVersion(), request);
              return new ModelAndView("recovery", "codes",
                  renewed.codes().stream().map(RecoveryCode::display).toList());
            })
            .orElseGet(() -> LoginPages.seeOther(SecurityConfiguration.EXPIRED)));
  }

  /** Vide si le mot de passe et le code sont bons ; sinon la page qui les refuse. Le code accepté est consommé. */
  private Optional<ModelAndView> refusalUnlessIdentified(AccountIdentity account, String password, String code) {
    char[] typed = password.toCharArray();
    try {
      LoginAnswer<AccountIdentity> answer = reauthentication.confirm(account, typed, code);
      return answer instanceof LoginAnswer.Accepted
          ? Optional.empty()
          : Optional.of(pages.again(new ModelAndView(VIEW), answer, REFUSED));
    } finally {
      Arrays.fill(typed, '\0');
    }
  }

  private ModelAndView change(AccountIdentity account, Password chosen, HttpServletRequest request) {
    OptionalLong version = passwords.change(account, chosen);
    if (version.isEmpty()) {
      return LoginPages.seeOther(SecurityConfiguration.EXPIRED);
    }
    session.keep(account.id(), version.getAsLong(), request);
    return LoginPages.seeOther(PAGE + "?done=password");
  }

  private Optional<PendingTotp> pendingPhone(AccountIdentity account, OptionalLong replacement) {
    return replacement.isPresent()
        ? renewal.pending(account.id(), account.username(), replacement.getAsLong())
        : Optional.empty();
  }

  /** Aucun changement en cours : le délai est passé, ou un autre l'a remplacé. */
  private static ModelAndView phoneChangeOver() {
    return LoginPages.seeOther(PAGE + "?done=phone-over");
  }

  private static ModelAndView showing(PendingTotp pending) {
    ModelAndView page = new ModelAndView(PHONE_VIEW);
    page.addObject("qr", QrCode.of(pending.uri()));
    page.addObject("secret", pending.secret().base32());
    return page;
  }

  private static ModelAndView refused(HttpStatus status, String reason) {
    return LoginPages.refused(new ModelAndView(VIEW), status, reason);
  }
}
