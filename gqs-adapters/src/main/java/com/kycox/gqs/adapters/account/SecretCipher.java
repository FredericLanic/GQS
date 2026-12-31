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

import com.kycox.gqs.core.AccountException;
import com.kycox.gqs.core.totp.TotpSecret;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Chiffre un secret TOTP en AES-256-GCM. Le numéro du compte est authentifié avec lui : un secret recopié sur un autre
 * compte ne se déchiffre pas. Forme : un octet de version, un nonce de 12 octets, le secret chiffré et son sceau.
 */
final class SecretCipher {

  static final int KEY_BYTES = 32;
  private static final byte FORMAT = 1;
  private static final int NONCE_BYTES = 12;
  private static final int TAG_BITS = 128;

  private final SecretKeySpec key;
  private final SecureRandom random = new SecureRandom();

  SecretCipher(byte[] key) {
    if (key.length != KEY_BYTES) {
      throw new IllegalArgumentException("Clé de chiffrement de " + KEY_BYTES + " octets attendue.");
    }
    this.key = new SecretKeySpec(key, "AES");
  }

  byte[] encrypt(TotpSecret secret, long accountId) {
    byte[] nonce = new byte[NONCE_BYTES];
    random.nextBytes(nonce);
    byte[] sealed = run(Cipher.ENCRYPT_MODE, nonce, secret.bytes(), accountId);
    return ByteBuffer.allocate(1 + nonce.length + sealed.length).put(FORMAT).put(nonce).put(sealed).array();
  }

  TotpSecret decrypt(byte[] encrypted, long accountId) {
    if (encrypted.length <= 1 + NONCE_BYTES || encrypted[0] != FORMAT) {
      throw unreadable(accountId);
    }
    byte[] nonce = Arrays.copyOfRange(encrypted, 1, 1 + NONCE_BYTES);
    byte[] sealed = Arrays.copyOfRange(encrypted, 1 + NONCE_BYTES, encrypted.length);
    return new TotpSecret(run(Cipher.DECRYPT_MODE, nonce, sealed, accountId));
  }

  private byte[] run(int mode, byte[] nonce, byte[] input, long accountId) {
    try {
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
      cipher.updateAAD(("gqs-totp:" + accountId).getBytes(StandardCharsets.US_ASCII));
      return cipher.doFinal(input);
    } catch (GeneralSecurityException refused) {
      throw unreadable(accountId);
    }
  }

  private static AccountException unreadable(long accountId) {
    return new AccountException("Secret TOTP du compte " + accountId
        + " illisible : mauvaise clé de chiffrement, ou donnée abîmée. Restaurez totp.key ou la base depuis votre "
        + "sauvegarde.");
  }
}
