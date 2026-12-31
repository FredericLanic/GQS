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
package com.kycox.gqs.core;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Le nom d'un compte, gardé en minuscules : « Alice » et « alice » sont le même. Peu de caractères sont admis : le nom
 * est réaffiché et journalisé.
 *
 * @param value le nom, en minuscules
 */
public record Username(String value) {

  private static final Pattern FORMAT = Pattern.compile("[a-z0-9][a-z0-9._-]{2,31}");

  public Username {
    value = value.toLowerCase(Locale.ROOT);
    if (!FORMAT.matcher(value).matches()) {
      // La valeur refusée n'est pas répétée : ce peut être un mot de passe saisi au mauvais endroit.
      throw new IllegalArgumentException("Nom de compte refusé : de 3 à 32 caractères parmi a-z, 0-9, « . », « _ » "
          + "et « - », en commençant par une lettre ou un chiffre.");
    }
  }

  @Override
  public String toString() {
    return value;
  }
}
