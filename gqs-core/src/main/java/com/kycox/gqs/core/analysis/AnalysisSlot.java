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
package com.kycox.gqs.core.analysis;

import java.util.Optional;
import java.util.concurrent.Callable;

/** La place d'analyse de ce poste : une seule analyse à la fois. */
public interface AnalysisSlot {

  /**
   * Fait le travail, sauf si une autre analyse tourne.
   *
   * @return le résultat du travail, vide si la place était prise
   */
  <T> Optional<T> ifFree(Callable<T> work) throws Exception;
}
