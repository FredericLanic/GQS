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

import com.kycox.gqs.core.RequestRemoval;

/** Le refus de supprimer une demande, le même pour l'API et pour les pages. */
final class RemovalRefusal {

  private RemovalRefusal() {
  }

  static void throwUnlessRemoved(RequestRemoval.Outcome outcome) {
    switch (outcome) {
      case REMOVED -> {
        // Rien à refuser.
      }
      case NOT_WAITING -> throw new ApiException(ErrorCode.NOT_WAITING);
      case UNKNOWN -> throw new ApiException(ErrorCode.NOT_FOUND);
    }
  }
}
