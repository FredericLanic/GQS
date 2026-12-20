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
package com.kycox.gqs.adapters.detection;

import com.kycox.gqs.core.InvalidProjectConfigurationException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Les fichiers du clone, lus avec méfiance : le dépôt est écrit par un inconnu. Un lien symbolique ou un chemin qui
 * sort du clone pourrait faire lire un fichier du poste ; un fichier énorme, remplir la mémoire.
 */
final class ProjectFiles {

  static final int MAXIMUM_SIZE = 1024 * 1024;

  private final Path root;

  ProjectFiles(Path sources) {
    try {
      this.root = sources.toRealPath();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Sans suivre les liens : un lien existe, mais n'est pas lu. */
  boolean exists(String relativePath) {
    return Files.exists(root.resolve(relativePath), LinkOption.NOFOLLOW_LINKS);
  }

  /**
   * @return le contenu, ou rien si le fichier n'existe pas
   * @throws InvalidProjectConfigurationException le fichier est un lien, sort du clone, est trop gros ou illisible
   */
  Optional<byte[]> read(String relativePath) {
    Path file = root.resolve(relativePath).normalize();
    if (!file.startsWith(root)) {
      throw refused(relativePath, "sort du dépôt");
    }
    if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
      return Optional.empty();
    }
    try {
      if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || !file.toRealPath().startsWith(root)) {
        throw refused(relativePath, "n'est pas un fichier ordinaire du dépôt");
      }
      if (Files.size(file) > MAXIMUM_SIZE) {
        throw refused(relativePath, "dépasse " + MAXIMUM_SIZE / 1024 + " Kio");
      }
      return Optional.of(Files.readAllBytes(file));
    } catch (IOException e) {
      throw refused(relativePath, "est illisible");
    }
  }

  private static InvalidProjectConfigurationException refused(String relativePath, String reason) {
    return new InvalidProjectConfigurationException(relativePath + " : le fichier " + reason + ".");
  }
}
