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
package com.kycox.gqs.adapters.password;

import com.kycox.gqs.core.AccountException;
import com.kycox.gqs.core.Password;
import com.kycox.gqs.core.PasswordHasher;
import com.kycox.gqs.core.login.PasswordVerifier;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;

/**
 * Argon2id, avec les réglages minimaux conseillés par l'OWASP : 19 Mio, 2 passes, 1 voie. L'empreinte est écrite au
 * format habituel {@code $argon2id$v=19$m=…,t=…,p=…$sel$empreinte}, qui porte ses réglages : ils pourront être
 * renforcés sans perdre les comptes existants.
 */
public final class Argon2PasswordHasher implements PasswordHasher, PasswordVerifier {

  private static final int SALT_BYTES = 16;
  private static final int HASH_BYTES = 32;
  private static final Cost DEFAULT_COST = new Cost(19 * 1024, 2, 1);
  private static final String PREFIX = "$argon2id$v=19$m=" + DEFAULT_COST.memoryKib() + ",t=" + DEFAULT_COST.iterations()
      + ",p=" + DEFAULT_COST.parallelism() + "$";
  private static final Pattern HASH = Pattern.compile(
      "\\$argon2id\\$v=19\\$m=(\\d{1,6}),t=(\\d{1,2}),p=(\\d)\\$([A-Za-z0-9+/]{22})\\$([A-Za-z0-9+/]{43})");
  /** Une empreinte modifiée dans la base ne doit pas pouvoir demander des gigaoctets ou des heures de calcul. */
  private static final int MAXIMUM_MEMORY_KIB = 64 * 1024;
  private static final int MAXIMUM_ITERATIONS = 10;
  private static final int MAXIMUM_PARALLELISM = 4;

  private final SecureRandom random = new SecureRandom();

  @Override
  public String hash(Password password) {
    byte[] salt = new byte[SALT_BYTES];
    random.nextBytes(salt);
    Base64.Encoder base64 = Base64.getEncoder().withoutPadding();
    return PREFIX + base64.encodeToString(salt) + "$" + base64.encodeToString(derive(password, salt, DEFAULT_COST));
  }

  /** Le calcul est refait avec les réglages de l'empreinte, et comparé en temps constant. */
  @Override
  public boolean matches(Password password, String hash) {
    Matcher parts = HASH.matcher(hash);
    if (!parts.matches()) {
      throw unreadable();
    }
    Cost cost = new Cost(Integer.parseInt(parts.group(1)), Integer.parseInt(parts.group(2)),
        Integer.parseInt(parts.group(3)));
    if (!cost.isAffordable()) {
      throw unreadable();
    }
    Base64.Decoder base64 = Base64.getDecoder();
    byte[] expected = base64.decode(parts.group(5));
    return MessageDigest.isEqual(expected, derive(password, base64.decode(parts.group(4)), cost));
  }

  /** L'empreinte n'est pas citée. */
  private static AccountException unreadable() {
    return new AccountException("Empreinte de mot de passe illisible dans la base.");
  }

  private record Cost(int memoryKib, int iterations, int parallelism) {

    boolean isAffordable() {
      return parallelism >= 1 && parallelism <= MAXIMUM_PARALLELISM
          && iterations >= 1 && iterations <= MAXIMUM_ITERATIONS
          && memoryKib >= 8 * parallelism && memoryKib <= MAXIMUM_MEMORY_KIB;
    }
  }

  private static byte[] derive(Password password, byte[] salt, Cost cost) {
    Argon2BytesGenerator generator = new Argon2BytesGenerator();
    generator.init(new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
        .withVersion(Argon2Parameters.ARGON2_VERSION_13)
        .withMemoryAsKB(cost.memoryKib())
        .withIterations(cost.iterations())
        .withParallelism(cost.parallelism())
        .withSalt(salt)
        .build());
    byte[] bytes = utf8(password);
    try {
      byte[] hash = new byte[HASH_BYTES];
      generator.generateBytes(bytes, hash);
      return hash;
    } finally {
      Arrays.fill(bytes, (byte) 0);
    }
  }

  /** Les octets du mot de passe, sans passer par une chaîne qu'on ne pourrait pas effacer. */
  private static byte[] utf8(Password password) {
    char[] characters = password.characters();
    ByteBuffer encoded = StandardCharsets.UTF_8.encode(CharBuffer.wrap(characters));
    byte[] bytes = new byte[encoded.remaining()];
    encoded.get(bytes);
    Arrays.fill(encoded.array(), (byte) 0);
    Arrays.fill(characters, '\0');
    return bytes;
  }
}
