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

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

/** Remplace la page d'erreur de Spring : ce qui échappe au reste de l'API garde la même forme de réponse. */
@RestController
class ErrorEndpoint implements ErrorController {

  private static final String PATH = "/error";

  /** Une erreur garde la méthode de la requête d'origine : toutes sont acceptées, lectures et écritures à part. */
  @RequestMapping(path = PATH,
      method = {RequestMethod.GET, RequestMethod.HEAD, RequestMethod.OPTIONS, RequestMethod.TRACE})
  ResponseEntity<ApiError> afterReading(HttpServletRequest request) {
    return error(request);
  }

  @RequestMapping(path = PATH,
      method = {RequestMethod.POST, RequestMethod.PUT, RequestMethod.PATCH, RequestMethod.DELETE})
  ResponseEntity<ApiError> afterWriting(HttpServletRequest request) {
    return error(request);
  }

  private static ResponseEntity<ApiError> error(HttpServletRequest request) {
    // Sans code, l'adresse /error a été appelée directement : il n'y a rien à y voir.
    ErrorCode code = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE) instanceof Integer status
        ? ErrorCode.forStatus(status) : ErrorCode.NOT_FOUND;
    return ResponseEntity.status(code.status()).contentType(MediaType.APPLICATION_JSON).body(code.body());
  }
}
