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
package com.kycox.gqs.adapters.sandbox;

import java.nio.charset.StandardCharsets;

/** Les derniers octets d'une sortie : un code inconnu ne doit pas remplir la mémoire de GQS. */
final class OutputTail {

  private final byte[] ring;
  private long written;

  OutputTail(int capacity) {
    this.ring = new byte[capacity];
  }

  synchronized void append(byte[] bytes, int length) {
    for (int i = 0; i < length; i++) {
      ring[(int) (written++ % ring.length)] = bytes[i];
    }
  }

  synchronized String text() {
    int size = (int) Math.min(written, ring.length);
    byte[] ordered = new byte[size];
    for (int i = 0; i < size; i++) {
      ordered[i] = ring[(int) ((written - size + i) % ring.length)];
    }
    return new String(ordered, StandardCharsets.UTF_8);
  }
}
