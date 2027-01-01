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

import com.kycox.gqs.adapters.home.ApiToken;
import com.kycox.gqs.core.AccountRole;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.DefaultSecurityFilterChain;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.util.matcher.AnyRequestMatcher;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;

/**
 * Deux entrées (D78). Les pages demandent une session, ouverte par un mot de passe et un TOTP. Tout le reste, API et
 * Swagger, demande le jeton local (D59), sans session.
 */
@Configuration
class SecurityConfiguration {

  static final String LOGIN = "/login";
  static final String EXPIRED = LOGIN + "?expired";
  static final String SIGN_UP = "/signup";
  private static final String STYLE = "/style.css";
  /** Les adresses des pages. Toute autre adresse, même inconnue, demande le jeton. */
  private static final String[] PAGES = {
      "/", PagesController.LIST, PagesController.LIST + "/**", AccountsController.LIST, AccountsController.LIST + "/**",
      MyAccountController.PAGE, MyAccountController.PAGE + "/**", LOGIN, LOGIN + "/**", SIGN_UP, "/logout", STYLE};
  private static final String CSRF_COOKIE = "GQS_CSRF";

  @Bean
  @Order(1)
  SecurityFilterChain pages(HttpSecurity http, CookieCsrfTokenRepository csrfTokens, ThymeleafViewResolver views,
      Clock clock) {
    http.securityMatcher(PAGES)
        .authorizeHttpRequests(rules -> rules
            .requestMatchers(LOGIN, LOGIN + "/**", SIGN_UP, STYLE).permitAll()
            .requestMatchers(AccountsController.LIST, AccountsController.LIST + "/**").hasRole(AccountRole.ADMIN.name())
            .anyRequest().authenticated())
        .csrf(csrf -> csrf.csrfTokenRepository(csrfTokens))
        // Les en-têtes des pages sont posés par PagesConfiguration.
        .headers(AbstractHttpConfigurer::disable)
        .requestCache(AbstractHttpConfigurer::disable)
        .logout(logout -> logout.logoutSuccessUrl(LOGIN))
        .exceptionHandling(refusals -> refusals
            .authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint(LOGIN))
            .accessDeniedHandler(new ExpiredForm()))
        .addFilterBefore(new SessionLifetime(clock), SecurityContextHolderFilter.class)
        .addFilterBefore(new ReadableFormsOnly(views), CsrfFilter.class);
    return http.build();
  }

  /**
   * Rien que le jeton : aucun cookie ne donne de droit ici, il n'y a donc ni session ni requête forgée à craindre. La
   * chaîne est faite à la main, pour n'avoir aucune protection de Spring Security à éteindre.
   */
  @Bean
  @Order(2)
  SecurityFilterChain api(ApiToken token, RefusalWriter refusals) {
    return new DefaultSecurityFilterChain(AnyRequestMatcher.INSTANCE, new TokenRequired(token, refusals));
  }

  /** Le jeton anti-CSRF tient dans un cookie : afficher la page de connexion n'ouvre pas de session sur le serveur. */
  @Bean
  CookieCsrfTokenRepository csrfTokens() {
    CookieCsrfTokenRepository tokens = new CookieCsrfTokenRepository();
    tokens.setCookieName(CSRF_COOKIE);
    tokens.setCookieCustomizer(cookie -> cookie.sameSite("Strict"));
    return tokens;
  }

  @Bean
  SecurityContextRepository securityContexts() {
    return new HttpSessionSecurityContextRepository();
  }
}
