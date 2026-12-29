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
package com.kycox.gqs.adapters.home;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Le nom de ce dossier de GQS, tiré au hasard une fois pour toutes et gardé dans un fichier. Son chemin ne suffirait
 * pas : deux distributions WSL, ou deux conteneurs, peuvent avoir le même et partager Docker.
 */
public final class HomeIdentifier {

  private static final Pattern FORMAT = Pattern.compile("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");

  private HomeIdentifier() {
  }

  /**
   * L'identifiant du fichier, créé au premier appel.
   *
   * @return vide si le fichier est illisible ou abîmé ; il n'est jamais remplacé en silence
   */
  public static Optional<String> readOrCreate(Path file) {
    try {
      return Optional.of(create(file));
    } catch (FileAlreadyExistsException alreadyCreated) {
      return read(file);
    } catch (IOException e) {
      return Optional.empty();
    }
  }

  private static String create(Path file) throws IOException {
    Files.createDirectories(file.toAbsolutePath().getParent());
    String value = UUID.randomUUID().toString();
    Files.writeString(file, value, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    return value;
  }

  private static Optional<String> read(Path file) {
    try {
      // Un éditeur de texte peut avoir ajouté une fin de ligne.
      return Optional.of(Files.readString(file).strip()).filter(value -> FORMAT.matcher(value).matches());
    } catch (IOException e) {
      return Optional.empty();
    }
  }
}
