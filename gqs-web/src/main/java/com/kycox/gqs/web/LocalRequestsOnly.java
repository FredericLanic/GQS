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
import java.util.List;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

/**
 * Refuse, avant de rien lire, ce qu'une page web ouverte sur ce poste pourrait envoyer : un nom d'hôte qui n'est pas
 * celui de ce poste (nom de domaine redirigé vers 127.0.0.1) ou l'origine d'un autre site. Aucun partage entre origines
 * (CORS) n'est accordé.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class LocalRequestsOnly extends OncePerRequestFilter {

  private final JsonMapper mapper;

  LocalRequestsOnly(JsonMapper mapper) {
    this.mapper = mapper;
  }

  @Override
  protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    // Un autre site ne doit pas afficher une page de GQS dans un cadre pour y faire cliquer à son insu.
    response.setHeader("X-Frame-Options", "DENY");
    if (isLocal(request)) {
      chain.doFilter(request, response);
    } else {
      refuse(response);
    }
  }

  private static boolean isLocal(HttpServletRequest request) {
    String host = request.getHeader(HttpHeaders.HOST);
    String origin = request.getHeader(HttpHeaders.ORIGIN);
    int port = request.getLocalPort();
    return host != null
        && List.of("127.0.0.1:" + port, "localhost:" + port).contains(host)
        && (origin == null || origin.equals("http://" + host));
  }

  private void refuse(HttpServletResponse response) throws IOException {
    response.setStatus(ErrorCode.FORBIDDEN_ORIGIN.status().value());
    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
    mapper.writeValue(response.getOutputStream(), ErrorCode.FORBIDDEN_ORIGIN.body());
  }
}
