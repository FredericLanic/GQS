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
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Le style des pages, seul fichier servi, et ce qui les protège : en-têtes et contrôle des formulaires. */
@Configuration
class PagesConfiguration implements WebMvcConfigurer {

  private static final String STYLE = "/style.css";
  /**
   * Un texte venu d'un dépôt inconnu qui échapperait à Thymeleaf ne pourrait ni lancer un script, ni joindre un autre
   * site. Swagger n'a pas cette règle : sa page a besoin de scripts.
   */
  private static final String CONTENT_POLICY =
      "default-src 'none'; style-src 'self'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'";

  private final AccountAccess access;

  PagesConfiguration(AccountAccess access) {
    this.access = access;
  }

  @Override
  public void addResourceHandlers(ResourceHandlerRegistry registry) {
    registry.addResourceHandler(STYLE).addResourceLocations("classpath:/static/");
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    String[] pages = {PagesController.PAGE, PagesController.PAGE + "/**",
        SecurityConfiguration.LOGIN, SecurityConfiguration.LOGIN + "/**", SecurityConfiguration.SIGN_UP,
        AccountsController.PAGE, AccountsController.PAGE + "/**",
        MyAccountController.PAGE, MyAccountController.PAGE + "/**"};
    registry.addInterceptor(new ProtectiveHeaders()).addPathPatterns(pages).addPathPatterns(STYLE);
    registry.addInterceptor(new FormsOfThisSiteOnly()).addPathPatterns(pages);
    registry.addInterceptor(new ClosedAccountSessions(access)).addPathPatterns(pages);
  }

  /** Les en-têtes de toute page. */
  static void protect(HttpServletResponse response) {
    response.setHeader("Content-Security-Policy", CONTENT_POLICY);
    response.setHeader("X-Content-Type-Options", "nosniff");
    response.setHeader("Referrer-Policy", "same-origin");
    // La liste des dépôts jugés, un secret TOTP ou des codes de secours ne restent pas sur le disque du navigateur.
    response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
  }

  private static final class ProtectiveHeaders implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
      protect(response);
      return true;
    }
  }
}
