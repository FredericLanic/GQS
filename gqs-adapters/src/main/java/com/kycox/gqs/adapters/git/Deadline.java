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
package com.kycox.gqs.adapters.git;

import com.kycox.gqs.core.RepositoryFetchException;
import com.kycox.gqs.core.RepositoryUrl;
import java.time.Duration;
import org.eclipse.jgit.lib.EmptyProgressMonitor;

/** Durée maximale d'une récupération : JGit s'arrête dès qu'elle est dépassée. */
final class Deadline extends EmptyProgressMonitor {

  private final Duration duration;
  private final long end;

  Deadline(Duration duration) {
    this.duration = duration;
    this.end = System.nanoTime() + duration.toNanos();
  }

  @Override
  public boolean isCancelled() {
    return System.nanoTime() - end >= 0;
  }

  /** Attente maximale d'une réponse du réseau ; JGit attend sans limite si elle vaut zéro. */
  int networkTimeoutSeconds() {
    return Math.toIntExact(Math.max(1, duration.toSeconds()));
  }

  void ensureNotExceeded(RepositoryUrl url) {
    ensureNotExceeded(url, null);
  }

  /** La cause garde la trace de ce que faisait JGit quand le temps a manqué. */
  void ensureNotExceeded(RepositoryUrl url, Throwable cause) {
    if (isCancelled()) {
      throw new RepositoryFetchException("Durée maximale de " + duration + " dépassée pour " + url, cause);
    }
  }
}
