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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Refuse, avant de lire ses champs, un formulaire envoyé sans {@code Origin}. {@link LocalRequestsOnly} a déjà refusé
 * l'origine d'un autre site, mais accepte qu'elle manque : l'API est protégée en plus par le JSON qu'elle exige, un
 * formulaire non. Un navigateur la donne toujours ; un programme a l'API.
 */
final class FormsOfThisSiteOnly implements HandlerInterceptor {

  @Override
  public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
    if (HttpMethod.POST.matches(request.getMethod()) && request.getHeader(HttpHeaders.ORIGIN) == null) {
      throw new ApiException(ErrorCode.FORBIDDEN_ORIGIN);
    }
    return true;
  }
}
