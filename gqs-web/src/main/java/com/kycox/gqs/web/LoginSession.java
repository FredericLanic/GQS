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

import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.Username;
import com.kycox.gqs.core.login.AccountIdentity;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.stereotype.Component;

/**
 * La session d'une connexion. Entre les deux facteurs elle ne donne aucun droit : elle retient seulement qui a donné le
 * bon mot de passe. L'identifiant de session change après chaque facteur.
 */
@Component
class LoginSession {

  static final String SIGNED_IN_AT = "gqs.signedInAt";
  private static final String AWAITING = "gqs.awaitingSecondFactor";
  /** Le temps laissé pour donner le code, ou pour installer le TOTP. */
  private static final Duration SECOND_FACTOR_TIME = Duration.ofMinutes(5);

  private final SecurityContextRepository contexts;
  private final CookieCsrfTokenRepository csrfTokens;
  private final Clock clock;

  LoginSession(SecurityContextRepository contexts, CookieCsrfTokenRepository csrfTokens, Clock clock) {
    this.contexts = contexts;
    this.csrfTokens = csrfTokens;
    this.clock = clock;
  }

  /** Après un mot de passe accepté : une session neuve, sans rien de la précédente. */
  void awaitSecondFactor(AccountIdentity account, HttpServletRequest request) {
    HttpSession previous = request.getSession(false);
    if (previous != null) {
      previous.invalidate();
    }
    SecurityContextHolder.clearContext();
    request.getSession(true).setAttribute(AWAITING,
        new Awaiting(account.id(), account.username().value(), account.role(), clock.instant()));
  }

  /** Qui doit encore donner son second facteur ; vide sans mot de passe accepté récemment. */
  Optional<AccountIdentity> awaiting(HttpServletRequest request) {
    HttpSession session = request.getSession(false);
    return Optional.ofNullable(session)
        .map(present -> present.getAttribute(AWAITING))
        .map(Awaiting.class::cast)
        .filter(awaiting -> clock.instant().isBefore(awaiting.since().plus(SECOND_FACTOR_TIME)))
        .map(awaiting -> new AccountIdentity(awaiting.id(), new Username(awaiting.username()), awaiting.role()));
  }

  /** Après le second facteur : la session donne enfin des droits. */
  void signIn(AccountIdentity account, HttpServletRequest request, HttpServletResponse response) {
    request.changeSessionId();
    HttpSession session = request.getSession();
    session.removeAttribute(AWAITING);
    session.setAttribute(SIGNED_IN_AT, clock.instant());
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
        new AccountPrincipal(account.id(), account.username().value(), account.role()), null,
        List.of(new SimpleGrantedAuthority("ROLE_" + account.role()))));
    SecurityContextHolder.setContext(context);
    contexts.saveContext(context, request, response);
    // Un jeton anti-CSRF connu avant la connexion ne sert plus après.
    csrfTokens.saveToken(null, request, response);
  }

  private record Awaiting(long id, String username, AccountRole role, Instant since) implements Serializable {
  }
}
