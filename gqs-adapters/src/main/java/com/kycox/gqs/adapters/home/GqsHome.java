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

import java.nio.file.Path;

/** Le dossier de GQS, {@code ~/.gqs} : le même pour tous les programmes de GQS de ce compte. */
public final class GqsHome {

  private GqsHome() {
  }

  public static Path directory() {
    return Path.of(System.getProperty("user.home"), ".gqs");
  }

  /** Le mot de passe de la base, écrit par le script qui la démarre (D68). */
  public static Path databasePasswordFile() {
    return directory().resolve("database.password");
  }

  /** Le jeton local, demandé à chaque appel de l'API web. */
  public static Path apiTokenFile() {
    return directory().resolve("api.token");
  }

  /** La clé qui chiffre les secrets TOTP de la base. La perdre les rend illisibles. */
  public static Path totpKeyFile() {
    return directory().resolve("totp.key");
  }

  /** L'identifiant de ce dossier, écrit sur les objets Docker. Ce n'est pas un secret. */
  public static Path identifierFile() {
    return directory().resolve("home.id");
  }
}
