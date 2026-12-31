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

import com.kycox.gqs.core.Username;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.OptionalLong;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * TOTP (RFC 6238) : HMAC-SHA256, 6 chiffres, 30 secondes. Un code vaut pendant son pas de temps, et un pas avant et
 * après, pour les horloges un peu décalées. Une application qui ignore l'algorithme annoncé et calcule en SHA-1 donne
 * des codes refusés.
 */
final class Totp {

  private static final String ALGORITHM = "HmacSHA256";
  private static final int DIGITS = 6;
  private static final int MODULO = 1_000_000;
  private static final Duration STEP = Duration.ofSeconds(30);
  private static final int TOLERATED_STEPS = 1;

  private Totp() {
  }

  /** Le code d'un pas de temps (RFC 6238). */
  static String code(byte[] key, long step) {
    byte[] hash = hmac(key, ByteBuffer.allocate(Long.BYTES).putLong(step).array());
    int offset = hash[hash.length - 1] & 0x0f;
    int number = ByteBuffer.wrap(hash, offset, Integer.BYTES).getInt() & Integer.MAX_VALUE;
    return String.format(Locale.ROOT, "%0" + DIGITS + "d", number % MODULO);
  }

  /**
   * Le pas de temps dont c'est le code, autour de l'instant donné. Tous les pas admis sont comparés, en temps constant.
   */
  static OptionalLong matchingStep(TotpSecret secret, String typed, Instant now) {
    long current = Math.floorDiv(now.getEpochSecond(), STEP.toSeconds());
    byte[] key = secret.bytes();
    byte[] expected = typed.getBytes(StandardCharsets.UTF_8);
    OptionalLong match = OptionalLong.empty();
    for (long step = current - TOLERATED_STEPS; step <= current + TOLERATED_STEPS; step++) {
      if (MessageDigest.isEqual(code(key, step).getBytes(StandardCharsets.UTF_8), expected)) {
        match = OptionalLong.of(step);
      }
    }
    return match;
  }

  /** Les applications montrent le code en deux groupes : les espaces saisis sont ignorés. */
  static String withoutSpaces(String typed) {
    return typed.replace(" ", "");
  }

  /** Vrai pour ce qui a la forme d'un code : six chiffres. */
  static boolean looksLikeACode(String typed) {
    return typed.matches("[0-9]{" + DIGITS + "}");
  }

  /** L'adresse {@code otpauth://} qui décrit le compte à une application (et que porte un QR code). */
  static String authenticatorUri(TotpSecret secret, Username username) {
    return "otpauth://totp/GQS:" + username + "?secret=" + secret.base32() + "&issuer=GQS&algorithm=SHA256&digits="
        + DIGITS + "&period=" + STEP.toSeconds();
  }

  private static byte[] hmac(byte[] key, byte[] message) {
    try {
      Mac mac = Mac.getInstance(ALGORITHM);
      mac.init(new SecretKeySpec(key, ALGORITHM));
      return mac.doFinal(message);
    } catch (GeneralSecurityException missing) {
      throw new IllegalStateException(ALGORITHM + " indisponible", missing);
    }
  }
}
