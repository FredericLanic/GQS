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
package com.kycox.gqs.adapters.account;

import com.kycox.gqs.adapters.home.OwnerOnlyFile;
import com.kycox.gqs.core.AccountException;
import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * La clé qui chiffre les secrets TOTP, gardée hors de la base, en Base64. Elle est relue à chaque usage et n'est jamais
 * remplacée en silence.
 */
final class TotpKeyFile {

  private final Path file;
  private final SecureRandom random = new SecureRandom();

  TotpKeyFile(Path file) {
    this.file = file;
  }

  boolean exists() {
    return Files.exists(file);
  }

  void create() {
    byte[] key = new byte[SecretCipher.KEY_BYTES];
    random.nextBytes(key);
    try {
      Files.createDirectories(file.toAbsolutePath().getParent());
      OwnerOnlyFile.create(file, Base64.getEncoder().encodeToString(key));
    } catch (IOException e) {
      throw new AccountException("Impossible de créer la clé TOTP : " + file, e);
    }
  }

  SecretCipher cipher() {
    try {
      // Un éditeur de texte peut avoir ajouté une fin de ligne.
      return new SecretCipher(Base64.getDecoder().decode(Files.readString(file).strip()));
    } catch (NoSuchFileException missing) {
      throw missing();
    } catch (CharacterCodingException | IllegalArgumentException damaged) {
      // La cause n'est pas gardée : son message peut citer des caractères de la clé.
      throw new AccountException("Clé TOTP abîmée : restaurez " + file
          + " depuis votre sauvegarde. Si aucun compte n'a activé son TOTP, supprimez-le.");
    } catch (IOException e) {
      throw new AccountException("Impossible de lire la clé TOTP : " + file, e);
    }
  }

  AccountException missing() {
    return new AccountException("Clé TOTP absente alors que des comptes s'en servent : restaurez " + file
        + " depuis votre sauvegarde.");
  }
}
