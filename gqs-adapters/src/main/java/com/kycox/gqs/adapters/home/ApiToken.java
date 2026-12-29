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
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Le jeton local de l'API web, gardé dans un fichier de ce compte : qui sait le lire peut appeler l'API. Il n'a rien à
 * voir avec le jeton Sonar. Pas de {@code toString} : la valeur ne doit pas finir dans un journal.
 */
public final class ApiToken {

  private static final int RANDOM_BYTES = 32;
  private static final SecureRandom RANDOM = new SecureRandom();
  /** 32 octets en base64 pour adresses, sans remplissage. */
  private static final Pattern FORMAT = Pattern.compile("[A-Za-z0-9_-]{43}");

  private final String value;

  private ApiToken(String value) {
    this.value = value;
  }

  /** Le jeton du fichier, créé au premier appel. Un fichier vide ou abîmé est refusé, jamais remplacé en silence. */
  public static ApiToken readOrCreate(Path file) {
    try {
      return create(file);
    } catch (FileAlreadyExistsException alreadyCreated) {
      return read(file);
    } catch (IOException e) {
      throw new UncheckedIOException("Impossible de créer le jeton de l'API : " + file, e);
    }
  }

  public String value() {
    return value;
  }

  private static ApiToken create(Path file) throws IOException {
    byte[] random = new byte[RANDOM_BYTES];
    RANDOM.nextBytes(random);
    String value = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    try (WritableByteChannel channel = Files.newByteChannel(file,
        Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE), readableByItsOwnerOnly(file))) {
      channel.write(ByteBuffer.wrap(value.getBytes(StandardCharsets.US_ASCII)));
    }
    return new ApiToken(value);
  }

  /** Sous Windows, le fichier hérite des droits du dossier personnel, déjà fermé aux autres comptes. */
  private static FileAttribute<?>[] readableByItsOwnerOnly(Path file) {
    return file.getFileSystem().supportedFileAttributeViews().contains("posix")
        ? new FileAttribute<?>[] {PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))}
        : new FileAttribute<?>[0];
  }

  private static ApiToken read(Path file) {
    String value;
    try {
      // Un éditeur de texte peut avoir ajouté une fin de ligne.
      value = Files.readString(file).strip();
    } catch (CharacterCodingException notText) {
      throw damaged(file);
    } catch (IOException e) {
      throw new UncheckedIOException("Impossible de lire le jeton de l'API : " + file, e);
    }
    if (!FORMAT.matcher(value).matches()) {
      throw damaged(file);
    }
    return new ApiToken(value);
  }

  private static IllegalStateException damaged(Path file) {
    return new IllegalStateException(
        "Jeton de l'API vide ou abîmé : supprimez " + file + ", un nouveau sera créé au prochain démarrage.");
  }
}
