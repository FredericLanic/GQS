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

import com.kycox.gqs.core.CheckStatus;

/** Ce que la page affiche du résultat d'un contrôle, dans l'ordre de lecture : ce qui bloque d'abord. Lu par Thymeleaf. */
enum CheckLabel {
  FAILED("Échec", Tone.BAD),
  NOT_EVALUATED("Non évalué", Tone.CAUTION),
  WARNING("Avertissement", Tone.CAUTION),
  PASSED("Réussi", Tone.GOOD);

  private final String text;
  private final Tone tone;

  CheckLabel(String text, Tone tone) {
    this.text = text;
    this.tone = tone;
  }

  static CheckLabel of(CheckStatus status) {
    return switch (status) {
      case FAILED -> FAILED;
      case NOT_EVALUATED -> NOT_EVALUATED;
      case WARNING -> WARNING;
      case PASSED -> PASSED;
    };
  }

  public String text() {
    return text;
  }

  public String cssClass() {
    return tone.cssClass();
  }
}
