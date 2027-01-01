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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Un code de secours, à usage unique : 16 caractères Base32, soit 80 bits tirés au hasard. Avec autant de hasard, une
 * empreinte rapide (SHA-256) suffit. Jamais affiché par {@code toString}.
 */
public final class RecoveryCode {

  private static final int BATCH = 10;
  private static final int RANDOM_BYTES = 10;
  private static final Pattern FORMAT = Pattern.compile("[A-Z2-7]{16}");

  private final String value;

  private RecoveryCode(String value) {
    this.value = value;
  }

  static RecoveryCode random(SecureRandom random) {
    byte[] bytes = new byte[RANDOM_BYTES];
    random.nextBytes(bytes);
    return new RecoveryCode(Base32.encode(bytes));
  }

  /** Les codes donnés en une fois. */
  static List<RecoveryCode> batch(SecureRandom random) {
    return Stream.generate(() -> random(random)).limit(BATCH).toList();
  }

  /** Ce qui a été saisi, avec ou sans tirets, espaces ou majuscules ; vide si ce n'est pas un code de secours. */
  static Optional<RecoveryCode> parse(String typed) {
    String value = typed.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    return FORMAT.matcher(value).matches() ? Optional.of(new RecoveryCode(value)) : Optional.empty();
  }

  /** La forme montrée à la personne : quatre groupes de quatre. */
  public String display() {
    return value.replaceAll("(.{4})(?!$)", "$1-");
  }

  /** Ce qui est enregistré. */
  String hash() {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.US_ASCII)));
    } catch (NoSuchAlgorithmException missing) {
      throw new IllegalStateException("SHA-256 indisponible", missing);
    }
  }

  @Override
  public String toString() {
    return "********";
  }
}
