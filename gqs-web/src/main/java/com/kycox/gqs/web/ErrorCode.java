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

import com.kycox.gqs.core.RequestQuota;
import org.springframework.http.HttpStatus;

/** Les erreurs de l'API. Les messages sont fixes : ni chemin du poste, ni jeton, ni texte reçu. */
enum ErrorCode {
  INVALID_BODY(HttpStatus.BAD_REQUEST, "Corps attendu : un objet JSON avec « url » et, au choix, « ref »."),
  INVALID_URL(HttpStatus.BAD_REQUEST, "Adresse refusée. Forme attendue : https://github.com/auteur/depot"),
  INVALID_REF(HttpStatus.BAD_REQUEST, "Référence Git refusée : branche, étiquette ou commit attendu."),
  INVALID_PAGE(HttpStatus.BAD_REQUEST, "Page refusée : « page » à partir de 1 ; dans l'API, « size » de 1 à 100."),
  BAD_REQUEST(HttpStatus.BAD_REQUEST, "Requête refusée."),
  TOKEN_REQUIRED(HttpStatus.UNAUTHORIZED, "Jeton de l'API absent ou faux : il est dans ~/.gqs/api.token."),
  FORBIDDEN_ORIGIN(HttpStatus.FORBIDDEN, "GQS ne répond qu'aux appels faits depuis ce poste, hors d'un autre site."),
  NOT_FOUND(HttpStatus.NOT_FOUND, "Rien à cette adresse : vérifiez le numéro de la demande."),
  METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "Méthode non permise à cette adresse."),
  NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE, "Format demandé non disponible à cette adresse."),
  NOT_WAITING(HttpStatus.CONFLICT,
      "Seule une demande en attente peut être supprimée : celle-ci est en cours ou terminée."),
  REQUEST_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "Corps trop grand : 4 Ko au plus."),
  UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Envoyez du JSON (Content-Type: application/json)."),
  QUEUE_FULL(HttpStatus.TOO_MANY_REQUESTS, "La file d'attente est pleine : réessayez plus tard."),
  QUOTA_REACHED(HttpStatus.TOO_MANY_REQUESTS, RequestQuota.MEMBER.rule()),
  REQUEST_UNREADABLE(HttpStatus.INTERNAL_SERVER_ERROR,
      "Cette demande a été modifiée hors de GQS et ne peut plus être lue : voyez le journal de l'API."),
  INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Erreur interne : voyez le journal de l'API."),
  ACCOUNTS_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE,
      "Comptes impossibles à lire ou à écrire : réessayez, puis voyez le journal de l'API."),
  QUEUE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE,
      "File d'attente impossible à lire ou à écrire : réessayez, puis voyez le journal de l'API.");

  private final HttpStatus status;
  private final String message;

  ErrorCode(HttpStatus status, String message) {
    this.status = status;
    this.message = message;
  }

  /** Le code d'un refus décidé par Spring ou Tomcat, d'après son statut. */
  static ErrorCode forStatus(int status) {
    return switch (status) {
      case 404 -> NOT_FOUND;
      case 405 -> METHOD_NOT_ALLOWED;
      case 406 -> NOT_ACCEPTABLE;
      case 413 -> REQUEST_TOO_LARGE;
      case 415 -> UNSUPPORTED_MEDIA_TYPE;
      default -> status >= 400 && status < 500 ? BAD_REQUEST : INTERNAL_ERROR;
    };
  }

  HttpStatus status() {
    return status;
  }

  ApiError body() {
    return new ApiError(name(), message);
  }
}
