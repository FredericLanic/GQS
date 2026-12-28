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
import java.time.Instant;

/**
 * Ce que l'API dit de l'état d'une demande, commun à la liste et au suivi. Ce qui n'est pas connu vaut {@code null} ;
 * {@code report} est le texte lu dans la file, pas encore vérifié.
 */
record StateDetails(String status, Instant startedAt, Instant finishedAt, String verdict, String report,
    String failure) {

  /** La demande a été modifiée hors de GQS : on ne sait rien de son état. */
  static final StateDetails UNREADABLE = new StateDetails("UNREADABLE", null, null, null, null, null);

  static StateDetails of(RequestState state) {
    return switch (state) {
      case RequestState.Waiting _ -> waiting();
      case RequestState.Running running -> running(running.startedAt());
      case RequestState.Judged judged -> done(judged);
      case RequestState.Failed failed -> failed(failed);
    };
  }

  private static StateDetails waiting() {
    return new StateDetails("WAITING", null, null, null, null, null);
  }

  private static StateDetails running(Instant startedAt) {
    return new StateDetails("RUNNING", startedAt, null, null, null, null);
  }

  private static StateDetails done(RequestState.Judged judged) {
    return new StateDetails("DONE", null, judged.finishedAt(), judged.verdict().name(), judged.report(), null);
  }

  /** La première ligne de la raison seulement : la suite d'un message d'erreur peut citer le poste. */
  private static StateDetails failed(RequestState.Failed failed) {
    String firstLine = failed.reason().lines().findFirst().orElse("");
    return new StateDetails("FAILED", null, failed.finishedAt(), null, null, firstLine);
  }
}
