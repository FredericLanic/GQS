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

/** La file d'attente des dépôts à juger, traités plus tard un par un. */
public interface ProjectQueue {

  /**
   * Met un dépôt en attente. Un même dépôt (sans tenir compte de la casse, comme GitHub) et une même référence déjà en
   * attente ne sont pas ajoutés deux fois.
   *
   * @throws QueueException si la file ne peut pas être lue ou écrite
   */
  QueueAddition add(RepositoryUrl url, GitRef ref);
}
