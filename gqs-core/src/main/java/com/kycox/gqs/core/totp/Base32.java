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
package com.kycox.gqs.core.totp;

/** L'écriture Base32 (RFC 4648) sans remplissage, attendue par les applications TOTP. Le JDK ne la propose pas. */
final class Base32 {

  private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
  private static final int BITS_PER_CHARACTER = 5;

  private Base32() {
  }

  static String encode(byte[] bytes) {
    int characters = (bytes.length * Byte.SIZE + BITS_PER_CHARACTER - 1) / BITS_PER_CHARACTER;
    StringBuilder text = new StringBuilder(characters);
    for (int index = 0; index < characters; index++) {
      text.append(ALPHABET.charAt(fiveBitsAt(bytes, index * BITS_PER_CHARACTER)));
    }
    return text.toString();
  }

  /** Les cinq bits qui commencent à cette position, pris dans deux octets voisins. */
  private static int fiveBitsAt(byte[] bytes, int position) {
    int first = position / Byte.SIZE;
    int pair = unsignedOrZero(bytes, first) << Byte.SIZE | unsignedOrZero(bytes, first + 1);
    int shift = 2 * Byte.SIZE - BITS_PER_CHARACTER - position % Byte.SIZE;
    return pair >> shift & ALPHABET.length() - 1;
  }

  /** Au-delà du dernier octet, les bits valent zéro. */
  private static int unsignedOrZero(byte[] bytes, int index) {
    return index < bytes.length ? Byte.toUnsignedInt(bytes[index]) : 0;
  }
}
