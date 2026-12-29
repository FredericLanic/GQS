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
package com.kycox.gqs.adapters.program;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Un programme de GQS qui travaille : celui qui traite une demande, ou qui a créé des objets Docker. Son numéro est
 * réutilisé par le système après sa fin : l'heure de son démarrage le distingue d'un autre.
 */
public record Runner(long pid, Instant startedAt) {

  /** L'heure de démarrage, recalculée à chaque lecture sous Linux, peut varier un peu. */
  private static final Duration TOLERANCE = Duration.ofSeconds(2);
  /** Pour un système qui ne donne pas l'heure de démarrage. */
  private static final Instant UNKNOWN = Instant.EPOCH;

  /** Ce programme. Sur un système qui ne donne pas l'heure de démarrage, il n'est dit ni « en cours » ni « fini ». */
  public static Runner current() {
    ProcessHandle process = ProcessHandle.current();
    return new Runner(process.pid(), process.info().startInstant().orElse(UNKNOWN));
  }

  /** Vrai seulement si ce programme tourne, sans aucun doute. */
  public boolean isAlive() {
    return running().flatMap(process -> process.info().startInstant()).filter(this::isMyStart).isPresent();
  }

  /** Vrai seulement si c'est le programme qui pose la question, sans aucun doute. */
  public boolean isCurrent() {
    return pid == ProcessHandle.current().pid() && isAlive();
  }

  /**
   * Vrai seulement si ce programme est fini, sans aucun doute : ce n'est pas le contraire de {@link #isAlive}. Si un
   * programme porte ce numéro et qu'une des deux heures manque, on ne sait pas : la réponse est non.
   */
  public boolean isGone() {
    return running()
        .map(process -> !startedAt.equals(UNKNOWN)
            && process.info().startInstant().filter(start -> !isMyStart(start)).isPresent())
        .orElse(true);
  }

  private Optional<ProcessHandle> running() {
    return ProcessHandle.of(pid).filter(ProcessHandle::isAlive);
  }

  private boolean isMyStart(Instant start) {
    return Duration.between(start, startedAt).abs().compareTo(TOLERANCE) <= 0;
  }
}
