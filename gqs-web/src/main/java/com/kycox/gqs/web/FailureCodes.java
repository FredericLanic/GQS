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

import com.kycox.gqs.core.AccountException;
import com.kycox.gqs.core.InvalidGitRefException;
import com.kycox.gqs.core.InvalidRepositoryUrlException;
import com.kycox.gqs.core.QueueException;
import com.kycox.gqs.core.QueueFullException;
import com.kycox.gqs.core.QuotaExceededException;
import com.kycox.gqs.core.UnreadableRequestException;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Le code qui décrit chaque erreur. Les messages des exceptions peuvent contenir l'adresse refusée (et un jeton) ou le
 * chemin de la file : ils ne sont jamais renvoyés, et seules les pannes vont au journal.
 */
final class FailureCodes {

  private static final Logger LOG = LoggerFactory.getLogger(FailureCodes.class);

  private FailureCodes() {
  }

  static ErrorCode logAndTranslate(RuntimeException failure) {
    return switch (failure) {
      case ApiException refusal -> refusal.code();
      case InvalidRepositoryUrlException _ -> ErrorCode.INVALID_URL;
      case InvalidGitRefException _ -> ErrorCode.INVALID_REF;
      case QueueFullException _ -> ErrorCode.QUEUE_FULL;
      case QuotaExceededException _ -> ErrorCode.QUOTA_REACHED;
      // Formulaire trop grand ou mal codé. Le message de Tomcat recopie la valeur reçue : il n'est pas journalisé.
      case InvalidParameterException refusal -> ErrorCode.forStatus(refusal.getErrorCode());
      case UnreadableRequestException _ -> {
        LOG.warn(failure.getMessage());
        yield ErrorCode.REQUEST_UNREADABLE;
      }
      case QueueException _ -> {
        LOG.error(failure.getMessage());
        yield ErrorCode.QUEUE_UNAVAILABLE;
      }
      case AccountException _ -> {
        LOG.error(failure.getMessage());
        yield ErrorCode.ACCOUNTS_UNAVAILABLE;
      }
      default -> {
        LOG.error("Erreur interne", failure);
        yield ErrorCode.INTERNAL_ERROR;
      }
    };
  }
}
