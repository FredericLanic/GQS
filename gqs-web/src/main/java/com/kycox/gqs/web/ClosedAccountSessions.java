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

import com.kycox.gqs.core.login.AccountAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Relit le compte à chaque page : une désactivation coupe tout de suite les sessions ouvertes, sans attendre leur fin.
 * Une panne de la base passe par la page d'erreur, comme les autres : la page demandée n'est pas montrée.
 */
final class ClosedAccountSessions implements HandlerInterceptor {

  private final AccountAccess access;

  ClosedAccountSessions(AccountAccess access) {
    this.access = access;
  }

  @Override
  public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
    HttpSession session = request.getSession(false);
    if (session == null || !(session.getAttribute(LoginSession.SIGNED_IN_AS) instanceof OpenAccount open)
        || open.isStillOpen(access)) {
      return true;
    }
    session.invalidate();
    SecurityContextHolder.clearContext();
    response.setStatus(HttpStatus.SEE_OTHER.value());
    response.setHeader(HttpHeaders.LOCATION, SecurityConfiguration.EXPIRED);
    return false;
  }
}
