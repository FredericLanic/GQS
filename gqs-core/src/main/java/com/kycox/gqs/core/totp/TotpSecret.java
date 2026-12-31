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

import java.security.SecureRandom;

/** Le secret partagé avec l'application du téléphone : 160 bits (RFC 4226). Jamais affiché par {@code toString}. */
public final class TotpSecret {

  static final int BYTES = 20;

  private final byte[] bytes;

  public TotpSecret(byte[] bytes) {
    if (bytes.length != BYTES) {
      throw new IllegalArgumentException("Secret TOTP refusé : " + BYTES + " octets attendus.");
    }
    this.bytes = bytes.clone();
  }

  static TotpSecret random(SecureRandom random) {
    byte[] bytes = new byte[BYTES];
    random.nextBytes(bytes);
    return new TotpSecret(bytes);
  }

  /** Une copie. */
  public byte[] bytes() {
    return bytes.clone();
  }

  /** La forme à saisir à la main dans l'application. */
  public String base32() {
    return Base32.encode(bytes);
  }

  @Override
  public String toString() {
    return "********";
  }
}
