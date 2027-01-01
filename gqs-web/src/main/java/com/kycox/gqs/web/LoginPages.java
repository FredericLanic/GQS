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

import com.kycox.gqs.core.login.LoginAnswer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.ModelAndView;

/** Ce que partagent les pages de connexion et d'inscription : les refus et les renvois. */
@Component
class LoginPages {

  private final Clock clock;

  LoginPages(Clock clock) {
    this.clock = clock;
  }

  static ModelAndView seeOther(String path) {
    return new ModelAndView("redirect:" + path, HttpStatus.SEE_OTHER);
  }

  /** La page redonnée après un refus, ou pendant une attente. Elle n'est pas rendue pour un essai accepté. */
  ModelAndView again(ModelAndView page, LoginAnswer<?> answer, String refusal) {
    return answer instanceof LoginAnswer.Delayed<?> wait
        ? delayed(page, wait.until(), "Trop d'essais.")
        : refused(page, HttpStatus.UNAUTHORIZED, refusal);
  }

  /** La page redonnée pendant une attente, avec sa cause. */
  ModelAndView delayed(ModelAndView page, Instant until, String cause) {
    return refused(page, HttpStatus.TOO_MANY_REQUESTS,
        cause + " Réessayez dans " + shown(Duration.between(clock.instant(), until)) + ".");
  }

  /** La page redonnée avec la raison du refus. */
  static ModelAndView refused(ModelAndView page, HttpStatus status, String reason) {
    page.setStatus(status);
    page.addObject("error", reason);
    return page;
  }

  /** Arrondie au-dessus : réessayer à l'heure dite doit être accepté. */
  static String shown(Duration delay) {
    long seconds = Math.max(1, delay.plusMillis(999).toSeconds());
    return seconds < 60 ? seconds + " s" : (seconds + 59) / 60 + " min";
  }
}
