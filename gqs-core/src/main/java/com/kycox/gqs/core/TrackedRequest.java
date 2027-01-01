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
import java.util.Optional;

/**
 * Une demande de la file telle qu'on la suit.
 *
 * @param id      le numéro de la demande
 * @param addedAt le moment de l'ajout
 * @param addedBy le compte qui l'a ajoutée, vide pour ce poste
 */
public record TrackedRequest(long id, RepositoryUrl url, GitRef ref, Instant addedAt, Optional<Username> addedBy,
    RequestState state) {
}
