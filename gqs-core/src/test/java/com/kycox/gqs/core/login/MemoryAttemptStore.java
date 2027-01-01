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
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/** Les compteurs d'essais, en mémoire. */
final class MemoryAttemptStore implements AttemptStore {

  final Map<String, Attempts> counters = new HashMap<>();

  @Override
  public Optional<Attempts> update(String key, Function<Optional<Attempts>, Attempts> change) {
    Optional<Attempts> before = Optional.ofNullable(counters.get(key));
    counters.put(key, change.apply(before));
    return before;
  }

  @Override
  public void forget(String key) {
    counters.remove(key);
  }

  @Override
  public void forgetAll() {
    counters.clear();
  }

  @Override
  public void forgetOlderThan(Instant instant) {
    counters.values().removeIf(attempts -> attempts.last().isBefore(instant));
  }
}
