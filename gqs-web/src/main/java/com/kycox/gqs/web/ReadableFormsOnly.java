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

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.springframework.http.HttpMethod;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.View;
import org.springframework.web.servlet.ViewResolver;

/**
 * Le contrôle anti-CSRF lit le formulaire avant la page : un formulaire trop grand ou mal codé échoue donc ici. Il est
 * refusé dans une page, comme les autres (D64), et rien n'est exécuté.
 */
final class ReadableFormsOnly extends OncePerRequestFilter {

  private final ViewResolver views;

  ReadableFormsOnly(ViewResolver views) {
    this.views = views;
  }

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (HttpMethod.POST.matches(request.getMethod())) {
      try {
        request.getParameterMap();
      } catch (InvalidParameterException refusal) {
        refuse(FailureCodes.logAndTranslate(refusal), request, response);
        return;
      }
    }
    chain.doFilter(request, response);
  }

  private void refuse(ErrorCode code, HttpServletRequest request, HttpServletResponse response)
      throws ServletException, IOException {
    response.setStatus(code.status().value());
    PagesConfiguration.protect(response);
    Map<String, Object> model =
        Map.of("message", code.body().message(), "heading", "Action impossible", "temporary", false);
    try {
      View page = views.resolveViewName("refusal", Locale.FRANCE);
      page.render(model, request, response);
    } catch (IOException | ServletException e) {
      throw e;
    } catch (Exception e) {
      throw new ServletException("Page de refus impossible à afficher", e);
    }
  }
}
