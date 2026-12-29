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

import java.time.Instant;

/** Où en est une demande. */
public sealed interface RequestState {

  /** Pas encore de résultat, et personne ne l'analyse. */
  record Waiting() implements RequestState {
  }

  /** Pas encore de résultat : le programme qui a pris la demande tourne toujours et ne l'a pas rendue (D54, D61). */
  record Running(Instant startedAt) implements RequestState {
  }

  /**
   * Le dépôt a été jugé.
   *
   * @param report le verdict détaillé, en JSON
   */
  record Judged(Instant finishedAt, CommitSha commit, Verdict verdict, String report) implements RequestState {
  }

  /** Le dépôt n'a pas pu être jugé, par sa faute. */
  record Failed(Instant finishedAt, String reason) implements RequestState {
  }
}
