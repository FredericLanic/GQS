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
package com.kycox.gqs.adapters.queue;

import java.time.Duration;
import java.time.Instant;

/**
 * Le programme qui traite une demande. Son numéro est réutilisé par le système après sa fin : l'heure de son démarrage le
 * distingue d'un autre.
 */
record Runner(long pid, Instant startedAt) {

  /** L'heure de démarrage, recalculée à chaque lecture sous Linux, peut varier un peu. */
  private static final Duration TOLERANCE = Duration.ofSeconds(2);

  /** Ce programme. Sur un système qui ne donne pas l'heure de démarrage, il n'est jamais dit « en cours ». */
  static Runner current() {
    ProcessHandle process = ProcessHandle.current();
    return new Runner(process.pid(), process.info().startInstant().orElse(Instant.EPOCH));
  }

  boolean isAlive() {
    return ProcessHandle.of(pid)
        .filter(ProcessHandle::isAlive)
        .flatMap(process -> process.info().startInstant())
        .filter(start -> Duration.between(start, startedAt).abs().compareTo(TOLERANCE) <= 0)
        .isPresent();
  }
}
