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

import com.kycox.gqs.core.RequestState;
import com.kycox.gqs.core.Verdict;
import java.util.Locale;

/** Ce que les pages affichent de l'état d'une demande : un texte, et une couleur qui ne fait que l'appuyer. Lu par Thymeleaf. */
enum StateLabel {
  WAITING("En attente", Tone.NEUTRAL),
  RUNNING("En cours", Tone.ACTIVE),
  PUBLISHABLE("Publiable", Tone.GOOD),
  PUBLISHABLE_WITH_WARNINGS("Publiable avec avertissements", Tone.CAUTION),
  REJECTED("Refusé", Tone.BAD),
  UNCERTAIN("Incertain", Tone.CAUTION),
  FAILED("Échec", Tone.BAD),
  UNREADABLE("Illisible", Tone.BAD);

  /** Les classes de {@code style.css}. */
  private enum Tone {
    NEUTRAL, ACTIVE, GOOD, CAUTION, BAD
  }

  private final String text;
  private final Tone tone;

  StateLabel(String text, Tone tone) {
    this.text = text;
    this.tone = tone;
  }

  static StateLabel of(RequestState state) {
    return switch (state) {
      case RequestState.Waiting _ -> WAITING;
      case RequestState.Running _ -> RUNNING;
      case RequestState.Judged judged -> of(judged.verdict());
      case RequestState.Failed _ -> FAILED;
    };
  }

  private static StateLabel of(Verdict verdict) {
    return switch (verdict) {
      case PUBLISHABLE -> PUBLISHABLE;
      case PUBLISHABLE_WITH_WARNINGS -> PUBLISHABLE_WITH_WARNINGS;
      case REJECTED -> REJECTED;
      case UNCERTAIN -> UNCERTAIN;
    };
  }

  public String text() {
    return text;
  }

  public String cssClass() {
    return tone.name().toLowerCase(Locale.ROOT);
  }
}
