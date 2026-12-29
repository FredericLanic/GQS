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
package com.kycox.gqs.core;

/**
 * Note les étapes d'une demande en cours, pour qui la suit (D66). Sans effet si ce programme n'a pas pris la demande ou
 * l'a rendue. Chaque méthode lève une {@link QueueException} si la file ne peut pas être lue ou écrite.
 */
public interface StepJournal {

  /** Commence une étape, et finit celle qui durait encore : il n'y en a qu'une à la fois. */
  void startStep(long requestId, AnalysisStep step);

  /** Finit l'étape qui dure, réussie ou non. */
  void finishStep(long requestId);
}
