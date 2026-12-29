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
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Exige le jeton local à toutes les adresses, sans exception, avant de lire le corps : un conteneur Docker ordinaire peut
 * joindre ce port et falsifier {@code Host}, mais pas lire le fichier du jeton. Deux formes : {@code Bearer} pour un
 * programme, {@code Basic} pour un navigateur, seul moyen pour lui d'ouvrir la page de Swagger. Le navigateur renvoie
 * {@code Basic} tout seul : le contrôle de {@code Origin}, fait avant par {@link LocalRequestsOnly}, reste nécessaire.
 */
@Component
@Order(LocalRequestsOnly.ORDER + 1)
class TokenRequired extends OncePerRequestFilter {

  /** Le nom à donner au navigateur ; le mot de passe est le jeton. */
  private static final String USER = "gqs";

  private final byte[] bearer;
  private final byte[] basic;
  private final RefusalWriter refusals;

  TokenRequired(ApiToken token, RefusalWriter refusals) {
    this.bearer = bytes("Bearer " + token.value());
    this.basic = bytes("Basic " + Base64.getEncoder().encodeToString(bytes(USER + ":" + token.value())));
    this.refusals = refusals;
  }

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    if (isAuthorized(request.getHeader(HttpHeaders.AUTHORIZATION))) {
      chain.doFilter(request, response);
    } else {
      response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"GQS\"");
      refusals.write(response, ErrorCode.TOKEN_REQUIRED);
    }
  }

  /** L'en-tête est comparé en entier, en temps constant : rien de ce que l'appelant envoie n'est décodé. */
  private boolean isAuthorized(String authorization) {
    if (authorization == null) {
      return false;
    }
    byte[] received = bytes(authorization);
    return MessageDigest.isEqual(bearer, received) || MessageDigest.isEqual(basic, received);
  }

  private static byte[] bytes(String text) {
    return text.getBytes(StandardCharsets.UTF_8);
  }
}
