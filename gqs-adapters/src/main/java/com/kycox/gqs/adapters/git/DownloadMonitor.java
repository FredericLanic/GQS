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

import com.kycox.gqs.core.RepositoryTooLargeException;
import com.kycox.gqs.core.RepositoryUrl;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.stream.Stream;
import org.eclipse.jgit.lib.EmptyProgressMonitor;

/**
 * Surveille un téléchargement : JGit s'arrête quand la durée ou la taille maximale est dépassée. JGit pose la question
 * entre deux objets, et le disque n'est relu qu'après une pause : le dépassement peut donc atteindre la taille d'un objet,
 * plus ce qui arrive pendant une pause.
 */
final class DownloadMonitor extends EmptyProgressMonitor {

  /** JGit pose la question à chaque objet, parfois des millions de fois : le disque n'est pas relu à chaque fois. */
  static final Duration PAUSE_BETWEEN_MEASURES = Duration.ofMillis(200);

  private final Deadline deadline;
  private final Path objects;
  private final long maximumBytes;
  private final long pause;
  private long lastMeasure;
  /** Gardé ici : JGit efface le dossier d'un clone annulé, qu'on ne peut donc plus mesurer après coup. */
  private boolean tooLarge;

  /** @param objects le dossier où Git range ce qu'il reçoit ; il peut ne pas exister encore */
  DownloadMonitor(Deadline deadline, Path objects, long maximumBytes, Duration pause) {
    this.deadline = deadline;
    this.objects = objects;
    this.maximumBytes = maximumBytes;
    this.pause = pause.toNanos();
    this.lastMeasure = System.nanoTime() - this.pause;
  }

  @Override
  public boolean isCancelled() {
    if (!tooLarge && System.nanoTime() - lastMeasure >= pause) {
      measure();
      lastMeasure = System.nanoTime();
    }
    return tooLarge || deadline.isCancelled();
  }

  /** Dernière mesure, une fois le téléchargement fini : un petit dépôt peut arriver entre deux mesures. */
  void ensureFinalSizeAccepted(RepositoryUrl url) {
    measure();
    ensureNotTooLarge(url, null);
  }

  /** La cause garde la trace de ce que faisait JGit quand il a été arrêté. */
  void ensureNotTooLarge(RepositoryUrl url, Throwable cause) {
    if (tooLarge) {
      throw new RepositoryTooLargeException(url,
          "plus de " + maximumBytes / CloneLimits.MEGABYTE + " Mo à télécharger, historique compris", cause);
    }
  }

  private void measure() {
    try (Stream<Path> files = Files.walk(objects)) {
      tooLarge = files.mapToLong(DownloadMonitor::size).sum() > maximumBytes;
    } catch (NoSuchFileException e) {
      // Rien n'est encore reçu.
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Zéro pour un fichier que Git vient de renommer ou d'effacer : il sera compté à la mesure suivante. */
  private static long size(Path path) {
    try {
      return Files.isRegularFile(path) ? Files.size(path) : 0;
    } catch (IOException e) {
      return 0;
    }
  }
}
