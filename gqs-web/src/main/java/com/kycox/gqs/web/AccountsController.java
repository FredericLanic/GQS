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

import com.kycox.gqs.core.login.AccountAdministration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;

/** Les comptes, pour les administrateurs seuls ({@link SecurityConfiguration}) : les lire, désactiver, réactiver. */
@Controller
class AccountsController {

  static final String LIST = "/accounts";
  private static final String VIEW = "accounts";

  private final AccountAdministration accounts;

  AccountsController(AccountAdministration accounts) {
    this.accounts = accounts;
  }

  @GetMapping(path = LIST, produces = MediaType.TEXT_HTML_VALUE)
  ModelAndView list() {
    return new ModelAndView(VIEW, "accounts", accounts.list().stream().map(AccountView::of).toList());
  }

  @PostMapping(LIST + "/{id}/disable")
  ModelAndView disable(@PathVariable String id) {
    return after(accounts.disable(RequestNumber.read(id)));
  }

  @PostMapping(LIST + "/{id}/enable")
  ModelAndView enable(@PathVariable String id) {
    return after(accounts.enable(RequestNumber.read(id)));
  }

  private ModelAndView after(AccountAdministration.Outcome outcome) {
    return switch (outcome) {
      case DONE -> LoginPages.seeOther(LIST);
      case UNKNOWN -> LoginPages.refused(list(), HttpStatus.NOT_FOUND, "Ce compte n'existe pas.");
      case LAST_ADMINISTRATOR ->
          LoginPages.refused(list(), HttpStatus.CONFLICT, "Le dernier administrateur actif reste actif.");
    };
  }
}
