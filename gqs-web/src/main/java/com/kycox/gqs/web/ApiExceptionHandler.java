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

import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Traduit chaque erreur de l'API en une réponse JSON fixe, d'après {@link FailureCodes}. */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  @ExceptionHandler
  ResponseEntity<ApiError> refused(RuntimeException failure) {
    return response(FailureCodes.logAndTranslate(failure));
  }

  /** Le corps n'a pas pu être lu en entier : appel coupé ou mal découpé. */
  @ExceptionHandler
  ResponseEntity<ApiError> unreadableBody(IOException failure) {
    return response(ErrorCode.BAD_REQUEST);
  }

  /** Les refus de Spring lui-même (adresse, méthode, type de contenu) prennent la même forme. */
  @Override
  protected ResponseEntity<Object> handleExceptionInternal(Exception refusal, Object body, HttpHeaders headers,
      HttpStatusCode status, WebRequest request) {
    return ResponseEntity.status(status).headers(headers).contentType(MediaType.APPLICATION_JSON)
        .body(ErrorCode.forStatus(status.value()).body());
  }

  /** Toujours du JSON, même si l'appelant demande autre chose : sinon Spring répondrait par une page d'erreur. */
  private static ResponseEntity<ApiError> response(ErrorCode code) {
    return ResponseEntity.status(code.status()).contentType(MediaType.APPLICATION_JSON).body(code.body());
  }
}
