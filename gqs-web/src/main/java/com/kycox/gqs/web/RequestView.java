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

import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.ListedRequest;
import com.kycox.gqs.core.RequestState;
import com.kycox.gqs.core.TrackedRequest;
import com.kycox.gqs.core.Username;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Une demande, prête à afficher : ce qui manque est {@code null}. Une demande illisible n'a que son numéro et son état.
 * Les méthodes sont publiques pour Thymeleaf, qui n'appelle pas les autres.
 *
 * @param repository l'auteur et le nom du dépôt
 * @param commit     le commit jugé
 * @param failure    la première ligne de la raison d'un échec
 */
record RequestView(long id, String repository, String ref, StateLabel state, String addedAt, String startedAt,
    String finishedAt, String commit, String failure, String addedBy) {

  /** Une demande sans compte : ligne de commande, jeton de l'API, ou d'avant les comptes. */
  private static final String NO_ACCOUNT = "ce poste";

  static RequestView of(ListedRequest listed) {
    try {
      return listed.request().map(RequestView::of).orElseGet(() -> unreadable(listed.id()));
    } catch (DateTimeException outOfRange) {
      // Date changée hors de GQS, trop lointaine pour être affichée : les autres demandes restent visibles.
      return unreadable(listed.id());
    }
  }

  static RequestView of(TrackedRequest request) {
    StateDetails details = StateDetails.of(request.state());
    String commit = request.state() instanceof RequestState.Judged judged ? judged.commit().value() : null;
    return new RequestView(request.id(), request.url().toString(), shown(request.ref()),
        StateLabel.of(request.state()), shown(request.addedAt()), shown(details.startedAt()),
        shown(details.finishedAt()), commit, details.failure(),
        request.addedBy().map(Username::value).orElse(NO_ACCOUNT));
  }

  public boolean isWaiting() {
    return state == StateLabel.WAITING;
  }

  public boolean isUnreadable() {
    return state == StateLabel.UNREADABLE;
  }

  /** Sans résultat, la page se recharge : la demande peut encore avancer. */
  public boolean isUnfinished() {
    return finishedAt == null;
  }

  private static RequestView unreadable(long id) {
    return new RequestView(id, null, null, StateLabel.UNREADABLE, null, null, null, null, null, null);
  }

  private static String shown(GitRef ref) {
    return ref.equals(GitRef.DEFAULT_BRANCH) ? "branche par défaut" : ref.name();
  }

  /** À l'heure de ce poste : l'API ne sert que lui. */
  private static String shown(Instant moment) {
    return moment == null ? null
        : DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm", Locale.FRANCE).withZone(ZoneId.systemDefault())
            .format(moment);
  }
}
