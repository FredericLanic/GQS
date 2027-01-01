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

import com.kycox.gqs.core.RequestLookup;
import com.kycox.gqs.core.RequestPage;
import com.kycox.gqs.core.Requester;
import java.util.List;

/**
 * Une page de la liste, prête à afficher. Les méthodes sont publiques pour Thymeleaf, qui n'appelle pas les autres.
 *
 * @param total     le nombre de demandes que le demandeur peut voir
 * @param page      le numéro de cette page, à partir de 1
 * @param pageCount le nombre de pages, au moins 1
 */
record RequestListView(List<RequestView> requests, long total, int page, long pageCount) {

  static RequestListView find(PageQuery query, RequestLookup requests, Requester requester) {
    RequestPage found = requests.findPage(query.page(), query.size(), requester);
    long pageCount = Math.max(1, Math.ceilDiv(found.total(), query.size()));
    return new RequestListView(found.requests().stream().map(RequestView::of).toList(), found.total(), query.page(),
        pageCount);
  }

  public boolean hasPrevious() {
    return page > 1 && page <= pageCount;
  }

  public boolean hasNext() {
    return page < pageCount;
  }

  /** L'adresse demandait une page après la dernière ; une file vide a son propre message. */
  public boolean isBeyondTheEnd() {
    return total > 0 && page > pageCount;
  }
}
