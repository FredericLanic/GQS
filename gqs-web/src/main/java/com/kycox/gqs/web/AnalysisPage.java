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

import com.kycox.gqs.core.RequestPage;
import java.util.List;

/** Une page de la liste, avec le nombre de demandes de toute la file. */
record AnalysisPage(int page, int size, long total, List<AnalysisSummary> analyses) {

  static AnalysisPage of(PageQuery query, RequestPage found) {
    return new AnalysisPage(query.page(), query.size(), found.total(),
        found.requests().stream().map(AnalysisSummary::of).toList());
  }
}
