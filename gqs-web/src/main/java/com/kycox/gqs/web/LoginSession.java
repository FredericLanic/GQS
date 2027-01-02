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
import com.kycox.gqs.core.login.AccountAccess;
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
import java.util.OptionalLong;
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
  static final String SIGNED_IN_AS = "gqs.signedInAs";
  private static final String AWAITING = "gqs.awaitingSecondFactor";
  private static final String CHANGING_PHONE = "gqs.changingPhone";
  /** Le temps laissé pour confirmer un nouveau téléphone, après s'être de nouveau identifié. */
  private static final Duration PHONE_CHANGE_TIME = Duration.ofMinutes(5);
  /** Le temps laissé pour donner le code, ou pour installer le TOTP. */
  private static final Duration SECOND_FACTOR_TIME = Duration.ofMinutes(5);

  private final SecurityContextRepository contexts;
  private final CookieCsrfTokenRepository csrfTokens;
  private final Clock clock;
  private final AccountAccess access;

  LoginSession(SecurityContextRepository contexts, CookieCsrfTokenRepository csrfTokens, Clock clock,
      AccountAccess access) {
    this.contexts = contexts;
    this.csrfTokens = csrfTokens;
    this.clock = clock;
    this.access = access;
  }

  /** Après un mot de passe accepté : une session neuve, sans rien de la précédente. */
  void awaitSecondFactor(AccountIdentity account, HttpServletRequest request) {
    HttpSession previous = request.getSession(false);
    if (previous != null) {
      previous.invalidate();
    }
    SecurityContextHolder.clearContext();
    // La version est celle lue avec l'empreinte vérifiée : un mot de passe changé depuis ne mène nulle part.
    OpenAccount open = new OpenAccount(account.id(), account.sessionVersion());
    request.getSession(true).setAttribute(AWAITING,
        new Awaiting(open, account.username().value(), account.role(), clock.instant()));
  }

  /**
   * Qui doit encore donner son second facteur ; vide sans mot de passe accepté récemment, ou si le compte a été désactivé
   * depuis.
   */
  Optional<AccountIdentity> awaiting(HttpServletRequest request) {
    HttpSession session = request.getSession(false);
    return Optional.ofNullable(session)
        .map(present -> present.getAttribute(AWAITING))
        .map(Awaiting.class::cast)
        .filter(awaiting -> clock.instant().isBefore(awaiting.since().plus(SECOND_FACTOR_TIME)))
        .filter(awaiting -> awaiting.account().isStillOpen(access))
        .map(awaiting -> new AccountIdentity(awaiting.account().id(), new Username(awaiting.username()),
            awaiting.role(), awaiting.account().sessionVersion()));
  }

  /** Après le second facteur : la session donne enfin des droits. */
  void signIn(AccountIdentity account, HttpServletRequest request, HttpServletResponse response) {
    request.changeSessionId();
    HttpSession session = request.getSession();
    // La version reste celle du mot de passe : une désactivation survenue entre les deux ferme la session.
    // Absent si un envoi simultané vient de connecter la session : il a déjà noté le compte.
    if (session.getAttribute(AWAITING) instanceof Awaiting awaiting) {
      session.setAttribute(SIGNED_IN_AS, awaiting.account());
    }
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

  /** Après un changement du compte, qui a fermé toutes ses sessions : celle qui l'a fait reste ouverte. */
  void keep(long accountId, long sessionVersion, HttpServletRequest request) {
    // Une autre requête de la session, arrivée après le changement, a pu la fermer : la réponse est rendue quand même,
    // avec les codes de secours qu'elle seule montre.
    if (request.getSession(false) == null) {
      return;
    }
    request.changeSessionId();
    request.getSession().setAttribute(SIGNED_IN_AS, new OpenAccount(accountId, sessionVersion));
  }

  /** Le compte tel que cette session l'a ouvert, avec sa version d'alors. */
  AccountIdentity signedIn(AccountPrincipal account, HttpServletRequest request) {
    OpenAccount open = (OpenAccount) request.getSession().getAttribute(SIGNED_IN_AS);
    return new AccountIdentity(account.id(), new Username(account.username()), account.role(), open.sessionVersion());
  }

  /** Après une nouvelle identification : cette session seule verra et confirmera le secret de cette version. */
  void startPhoneChange(long replacementVersion, HttpServletRequest request) {
    request.getSession().setAttribute(CHANGING_PHONE, new PhoneChange(replacementVersion, clock.instant()));
  }

  /** La version du secret à confirmer ; vide sans changement commencé récemment. */
  OptionalLong phoneChange(HttpServletRequest request) {
    if (request.getSession().getAttribute(CHANGING_PHONE) instanceof PhoneChange change
        && clock.instant().isBefore(change.since().plus(PHONE_CHANGE_TIME))) {
      return OptionalLong.of(change.replacementVersion());
    }
    return OptionalLong.empty();
  }

  void endPhoneChange(HttpServletRequest request) {
    HttpSession session = request.getSession(false);
    if (session != null) {
      session.removeAttribute(CHANGING_PHONE);
    }
  }

  private record PhoneChange(long replacementVersion, Instant since) implements Serializable {
  }

  private record Awaiting(OpenAccount account, String username, AccountRole role, Instant since) implements Serializable {
  }
}
