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

import com.kycox.gqs.adapters.database.DatabaseSettings;
import com.kycox.gqs.adapters.database.GqsDatabase;
import com.kycox.gqs.core.AccountException;
import com.kycox.gqs.core.totp.StoredTotp;
import com.kycox.gqs.core.totp.TotpRegistry;
import com.kycox.gqs.core.totp.TotpSecret;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

/** Les TOTP et codes de secours, dans la base de GQS. Le secret y est chiffré avec la clé de {@link TotpKeyFile}. */
public final class PostgresTotpRegistry implements TotpRegistry {

  /** Sans ligne écrite, le compte a déjà un TOTP actif. */
  private static final String SAVE_PENDING = """
      INSERT INTO totp (account_id, secret) VALUES (?, ?)
      ON CONFLICT (account_id) DO UPDATE SET secret = EXCLUDED.secret, version = totp.version + 1
      WHERE NOT totp.active""";

  private static final String ACTIVATE = """
      UPDATE totp SET active = TRUE, last_step = ?
      WHERE account_id = ? AND version = ? AND NOT active""";

  /** La première activation reste notée : le compte n'est plus de ceux qu'une inscription supprime. */
  private static final String REMEMBER_ACTIVATION =
      "UPDATE account SET activated_at = COALESCE(activated_at, ?) WHERE id = ?";

  private static final String ACCEPT_STEP = """
      UPDATE totp SET last_step = ?
      WHERE account_id = ? AND version = ? AND active AND last_step < ?""";

  private static final String SAVE_REPLACEMENT = """
      INSERT INTO totp_replacement (account_id, secret)
      SELECT account_id, ? FROM totp WHERE account_id = ? AND active
      ON CONFLICT (account_id) DO UPDATE SET secret = EXCLUDED.secret, version = EXCLUDED.version
      RETURNING version""";

  /** Sans ligne changée, le secret n'est plus en attente ou le compte est désactivé. */
  private static final String REPLACE = """
      UPDATE totp SET secret = replacement.secret, version = totp.version + 1, last_step = ?
      FROM totp_replacement replacement, account
      WHERE totp.account_id = ? AND totp.active AND replacement.account_id = totp.account_id
        AND replacement.version = ? AND account.id = totp.account_id AND account.disabled_at IS NULL
        AND account.session_version = ?""";
  private static final String STILL_OPEN = """
      SELECT 1 FROM totp JOIN account ON account.id = totp.account_id
      WHERE totp.account_id = ? AND totp.active AND account.disabled_at IS NULL AND account.session_version = ?""";
  private static final String FORGET_REPLACEMENT = "DELETE FROM totp_replacement WHERE account_id = ?";
  private static final String CLOSE_SESSIONS =
      "UPDATE account SET session_version = session_version + 1 WHERE id = ? RETURNING session_version";

  private static final String USE_RECOVERY_CODE = """
      UPDATE recovery_code SET used_at = ?
      WHERE account_id = ? AND code_hash = ? AND used_at IS NULL
        AND EXISTS (SELECT 1 FROM totp WHERE totp.account_id = recovery_code.account_id AND totp.active)""";

  private final GqsDatabase database;
  private final TotpKeyFile keyFile;
  private final Clock clock = Clock.systemUTC();

  public PostgresTotpRegistry(DatabaseSettings settings, Path keyFile) {
    this.database = AccountDatabase.of(settings);
    this.keyFile = new TotpKeyFile(keyFile);
  }

  @Override
  public boolean savePending(long accountId, TotpSecret secret) {
    return database.inTransaction(connection -> {
      createTheKeyOnFirstUse(connection);
      try (PreparedStatement saving = connection.prepareStatement(SAVE_PENDING)) {
        saving.setLong(1, accountId);
        saving.setBytes(2, keyFile.cipher().encrypt(secret, accountId));
        return saving.executeUpdate() == 1;
      }
    });
  }

  @Override
  public Optional<StoredTotp> find(long accountId) {
    return read("SELECT secret, active, version FROM totp WHERE account_id = ?", accountId);
  }

  @Override
  public Optional<StoredTotp> findReplacement(long accountId) {
    return read("SELECT secret, FALSE, version FROM totp_replacement WHERE account_id = ?", accountId);
  }

  private Optional<StoredTotp> read(String secretActiveAndVersion, long accountId) {
    return database.reading(connection -> {
      try (PreparedStatement query = connection.prepareStatement(secretActiveAndVersion)) {
        query.setLong(1, accountId);
        try (ResultSet found = query.executeQuery()) {
          return found.next()
              ? Optional.of(new StoredTotp(keyFile.cipher().decrypt(found.getBytes(1), accountId),
                  found.getBoolean(2), found.getLong(3)))
              : Optional.empty();
        }
      }
    });
  }

  @Override
  public boolean isActive(long accountId) {
    return database.reading(connection -> {
      try (PreparedStatement query = connection.prepareStatement("SELECT 1 FROM totp WHERE account_id = ? AND active")) {
        query.setLong(1, accountId);
        try (ResultSet found = query.executeQuery()) {
          return found.next();
        }
      }
    });
  }

  @Override
  public boolean activate(long accountId, long version, long step, List<String> recoveryCodeHashes) {
    return database.inTransaction(connection -> {
      try (PreparedStatement activation = connection.prepareStatement(ACTIVATE)) {
        activation.setLong(1, step);
        activation.setLong(2, accountId);
        activation.setLong(3, version);
        if (activation.executeUpdate() == 0) {
          return false;
        }
      }
      saveRecoveryCodes(connection, accountId, recoveryCodeHashes);
      rememberActivation(connection, accountId);
      return true;
    });
  }

  @Override
  public boolean acceptStep(long accountId, long version, long step) {
    return database.inTransaction(connection -> {
      try (PreparedStatement acceptance = connection.prepareStatement(ACCEPT_STEP)) {
        acceptance.setLong(1, step);
        acceptance.setLong(2, accountId);
        acceptance.setLong(3, version);
        acceptance.setLong(4, step);
        return acceptance.executeUpdate() == 1;
      }
    });
  }

  @Override
  public boolean useRecoveryCode(long accountId, String codeHash) {
    return database.inTransaction(connection -> {
      try (PreparedStatement use = connection.prepareStatement(USE_RECOVERY_CODE)) {
        use.setString(1, clock.instant().toString());
        use.setLong(2, accountId);
        use.setString(3, codeHash);
        return use.executeUpdate() == 1;
      }
    });
  }

  @Override
  public OptionalLong saveReplacement(long accountId, TotpSecret secret) {
    return database.inTransaction(connection -> {
      createTheKeyOnFirstUse(connection);
      try (PreparedStatement saving = connection.prepareStatement(SAVE_REPLACEMENT)) {
        saving.setBytes(1, keyFile.cipher().encrypt(secret, accountId));
        saving.setLong(2, accountId);
        try (ResultSet saved = saving.executeQuery()) {
          return saved.next() ? OptionalLong.of(saved.getLong(1)) : OptionalLong.empty();
        }
      }
    });
  }

  @Override
  public OptionalLong replace(long accountId, long version, long step, long expectedSessionVersion) {
    return database.inTransaction(connection -> {
      try (PreparedStatement replacement = connection.prepareStatement(REPLACE)) {
        replacement.setLong(1, step);
        replacement.setLong(2, accountId);
        replacement.setLong(3, version);
        replacement.setLong(4, expectedSessionVersion);
        if (replacement.executeUpdate() == 0) {
          return OptionalLong.empty();
        }
      }
      try (PreparedStatement forgetting = connection.prepareStatement(FORGET_REPLACEMENT)) {
        forgetting.setLong(1, accountId);
        forgetting.executeUpdate();
      }
      return OptionalLong.of(closeSessions(connection, accountId));
    });
  }

  @Override
  public OptionalLong replaceRecoveryCodes(long accountId, long expectedSessionVersion,
      List<String> recoveryCodeHashes) {
    return database.inTransaction(connection -> {
      try (PreparedStatement query = connection.prepareStatement(STILL_OPEN)) {
        query.setLong(1, accountId);
        query.setLong(2, expectedSessionVersion);
        try (ResultSet found = query.executeQuery()) {
          if (!found.next()) {
            return OptionalLong.empty();
          }
        }
      }
      try (PreparedStatement deletion = connection.prepareStatement("DELETE FROM recovery_code WHERE account_id = ?")) {
        deletion.setLong(1, accountId);
        deletion.executeUpdate();
      }
      saveRecoveryCodes(connection, accountId, recoveryCodeHashes);
      return OptionalLong.of(closeSessions(connection, accountId));
    });
  }

  private static long closeSessions(Connection connection, long accountId) throws SQLException {
    try (PreparedStatement closing = connection.prepareStatement(CLOSE_SESSIONS)) {
      closing.setLong(1, accountId);
      try (ResultSet closed = closing.executeQuery()) {
        closed.next();
        return closed.getLong(1);
      }
    }
  }

  /** Une clé n'est créée que si aucun TOTP actif n'a besoin de l'ancienne. Le verrou des écritures évite deux créations. */
  private void createTheKeyOnFirstUse(Connection connection) throws SQLException {
    if (keyFile.exists()) {
      return;
    }
    try (Statement statement = connection.createStatement();
        ResultSet any = statement.executeQuery("SELECT 1 FROM totp WHERE active LIMIT 1")) {
      if (any.next()) {
        throw keyFile.missing();
      }
    }
    keyFile.create();
  }

  private void rememberActivation(Connection connection, long accountId) throws SQLException {
    try (PreparedStatement update = connection.prepareStatement(REMEMBER_ACTIVATION)) {
      update.setString(1, clock.instant().toString());
      update.setLong(2, accountId);
      update.executeUpdate();
    }
  }

  private static void saveRecoveryCodes(Connection connection, long accountId, List<String> hashes)
      throws SQLException {
    try (PreparedStatement insertion = connection.prepareStatement(
        "INSERT INTO recovery_code (account_id, code_hash) VALUES (?, ?)")) {
      for (String hash : hashes) {
        insertion.setLong(1, accountId);
        insertion.setString(2, hash);
        insertion.addBatch();
      }
      insertion.executeBatch();
    }
  }
}
