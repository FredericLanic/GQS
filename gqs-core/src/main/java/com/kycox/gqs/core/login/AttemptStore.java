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
package com.kycox.gqs.core.login;

import java.time.Instant;
import java.util.Optional;
import java.util.function.Function;

/** Les compteurs d'essais, gardés d'un démarrage à l'autre. */
public interface AttemptStore {

  /**
   * Remplace le compteur de cette clé par ce que donne {@code change}, sans qu'un autre essai puisse s'intercaler. Rend
   * le compteur d'avant.
   */
  Optional<Attempts> update(String key, Function<Optional<Attempts>, Attempts> change);

  void forget(String key);

  void forgetAll();

  /** Efface les compteurs sans essai depuis cet instant. */
  void forgetOlderThan(Instant instant);
}
