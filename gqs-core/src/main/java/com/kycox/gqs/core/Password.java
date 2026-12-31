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

import java.nio.CharBuffer;
import java.text.Normalizer;
import java.util.Arrays;

/**
 * Un mot de passe choisi, jamais affiché. Seule sa longueur est contrôlée. Il est effacé de la mémoire à la fermeture.
 * Un même texte saisi de deux façons (« é » en un ou deux caractères) donne le même mot de passe (forme NFC).
 */
public final class Password implements AutoCloseable {

  static final int MINIMUM_LENGTH = 12;
  /** Borne le travail de l'empreinte, quand le mot de passe viendra du web. */
  static final int MAXIMUM_LENGTH = 128;

  private final char[] characters;

  /** Garde une copie : l'appelant efface la sienne. */
  public Password(char[] typed) {
    char[] composed = composed(typed);
    if (composed.length < MINIMUM_LENGTH || composed.length > MAXIMUM_LENGTH) {
      Arrays.fill(composed, '\0');
      throw new IllegalArgumentException(
          "Mot de passe refusé : de " + MINIMUM_LENGTH + " à " + MAXIMUM_LENGTH + " caractères.");
    }
    this.characters = composed;
  }

  /** Une copie en forme NFC. Une chaîne, qu'on ne peut pas effacer, n'est créée que s'il faut recomposer. */
  private static char[] composed(char[] typed) {
    CharBuffer text = CharBuffer.wrap(typed);
    return Normalizer.isNormalized(text, Normalizer.Form.NFC)
        ? typed.clone()
        : Normalizer.normalize(text, Normalizer.Form.NFC).toCharArray();
  }

  /** Une copie, à effacer après usage. */
  public char[] characters() {
    return characters.clone();
  }

  @Override
  public void close() {
    Arrays.fill(characters, '\0');
  }

  @Override
  public String toString() {
    return "********";
  }
}
