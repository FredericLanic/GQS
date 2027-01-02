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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.adapters.queue.TestDatabase;
import com.kycox.gqs.core.AccountException;
import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.Username;
import com.kycox.gqs.core.totp.SecondFactor;
import com.kycox.gqs.core.totp.StoredTotp;
import com.kycox.gqs.core.totp.TotpSecret;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PostgresTotpRegistryTest {

  private static final TotpSecret SECRET = new TotpSecret("12345678901234567890123456789012".getBytes());
  private static final TotpSecret OTHER = new TotpSecret("abcdefghijklmnopqrstuvwxyzabcdef".getBytes());

  @TempDir
  private Path folder;

  private TestDatabase database;
  private Path keyFile;
  private PostgresTotpRegistry registry;
  private long alice;
  private long bob;

  @BeforeEach
  void createTwoAccounts() {
    database = TestDatabase.emptied();
    keyFile = folder.resolve("totp.key");
    PostgresAccountRegistry accounts = new PostgresAccountRegistry(database.settings(folder));
    alice = accounts.register(new Username("alice"), "empreinte", AccountRole.USER);
    bob = accounts.register(new Username("bob"), "empreinte", AccountRole.USER);
    registry = new PostgresTotpRegistry(database.settings(folder), keyFile);
  }

  @Test
  void keepsAPendingSecretThatOnlyTheKeyCanRead() throws IOException, SQLException {
    assertThat(registry.savePending(alice, SECRET)).isTrue();

    StoredTotp stored = registry.find(alice).orElseThrow();
    assertThat(stored.secret().bytes()).isEqualTo(SECRET.bytes());
    assertThat(stored.active()).isFalse();
    assertThat(Files.readString(keyFile)).hasSize(44);
    assertThat(column("SELECT secret FROM totp")).doesNotContain("12345678901234567890123456789012");
    assertThat(registry.find(bob)).isEmpty();
  }

  @Test
  void activatesOnlyTheSecretThatWasVerified() {
    registry.savePending(alice, SECRET);
    long read = registry.find(alice).orElseThrow().version();
    registry.savePending(alice, OTHER);

    assertThat(registry.activate(alice, read, 100, List.of("a"))).isFalse();
    assertThat(registry.useRecoveryCode(alice, "a")).isFalse();
    assertThat(registry.activate(alice, read + 1, 100, List.of("a"))).isTrue();
    assertThat(registry.find(alice).orElseThrow().active()).isTrue();
  }

  @Test
  void remembersTheFirstActivationOfAnAccount() throws SQLException {
    String activated = "SELECT count(*) FROM account WHERE activated_at IS NOT NULL AND id = " + alice;
    registry.savePending(alice, SECRET);
    assertThat(column(activated)).isEqualTo("0");

    registry.activate(alice, registry.find(alice).orElseThrow().version(), 100, List.of("a"));

    assertThat(column(activated)).isEqualTo("1");

    String date = "SELECT activated_at FROM account WHERE id = " + alice;
    String first = column(date);
    try (Connection connection = database.connect(); Statement statement = connection.createStatement()) {
      statement.execute("DELETE FROM totp");
    }
    registry.savePending(alice, OTHER);
    registry.activate(alice, registry.find(alice).orElseThrow().version(), 200, List.of("b"));

    assertThat(column(date)).isEqualTo(first);
  }

  @Test
  void saysWhetherATotpIsActiveEvenWithoutTheKey() throws IOException {
    registry.savePending(alice, SECRET);
    assertThat(registry.isActive(alice)).isFalse();
    registry.activate(alice, 1, 100, List.of("a"));
    Files.delete(keyFile);

    assertThat(registry.isActive(alice)).isTrue();
    assertThat(registry.isActive(bob)).isFalse();
  }

  @Test
  void neverReplacesAnActiveTotp() {
    activate(alice, "a");

    assertThat(registry.savePending(alice, OTHER)).isFalse();
    assertThat(registry.activate(alice, 1, 200, List.of("b"))).isFalse();
    assertThat(registry.find(alice).orElseThrow().secret().bytes()).isEqualTo(SECRET.bytes());
  }

  @Test
  void acceptsOnlyAStepNewerThanTheLast() {
    activate(alice, "a");

    assertThat(registry.acceptStep(alice, 1, 100)).isFalse();
    assertThat(registry.acceptStep(alice, 1, 101)).isTrue();
    assertThat(registry.acceptStep(alice, 1, 101)).isFalse();
    assertThat(registry.acceptStep(bob, 1, 101)).isFalse();
  }

  @Test
  void acceptsNoStepOfAPendingSecret() {
    registry.savePending(alice, SECRET);

    assertThat(registry.acceptStep(alice, 1, 101)).isFalse();
  }

  @Test
  void acceptsNoStepOfASecretThatWasReplaced() {
    activate(alice, "a");
    registry.saveReplacement(alice, OTHER);

    assertThat(registry.replace(alice, registry.findReplacement(alice).orElseThrow().version(), 150, 1)).hasValue(2);

    assertThat(registry.acceptStep(alice, 1, 200)).isFalse();
    assertThat(registry.acceptStep(alice, 2, 200)).isTrue();
  }

  @Test
  void keepsTheOldSecretUntilTheNewOneIsConfirmed() {
    assertThat(registry.saveReplacement(alice, OTHER)).isEmpty();
    activate(alice, "a");

    long first = registry.saveReplacement(alice, OTHER).orElseThrow();
    long second = registry.saveReplacement(alice, OTHER).orElseThrow();

    assertThat(registry.find(alice).orElseThrow().secret().bytes()).isEqualTo(SECRET.bytes());
    assertThat(registry.replace(alice, first, 150, 1)).isEmpty();
    // Une session d'avant un changement du compte ne remplace rien.
    assertThat(registry.replace(alice, second, 150, 9)).isEmpty();
    assertThat(registry.replace(alice, second, 150, 1)).isPresent();
    assertThat(registry.find(alice).orElseThrow().secret().bytes()).isEqualTo(OTHER.bytes());
    assertThat(registry.findReplacement(alice)).isEmpty();
    assertThat(registry.useRecoveryCode(alice, "a")).isTrue();
  }

  @Test
  void replacesEveryRecoveryCodeOfAnActiveTotp() {
    assertThat(registry.replaceRecoveryCodes(alice, 1, List.of("b"))).isEmpty();
    activate(alice, "a");

    assertThat(registry.replaceRecoveryCodes(alice, 9, List.of("c"))).isEmpty();
    assertThat(registry.replaceRecoveryCodes(alice, 1, List.of("b"))).hasValue(2);

    assertThat(registry.useRecoveryCode(alice, "a")).isFalse();
    assertThat(registry.useRecoveryCode(alice, "b")).isTrue();
  }

  @Test
  void changesNothingForADisabledAccount() {
    activate(alice, "a");
    long replacement = registry.saveReplacement(alice, OTHER).orElseThrow();
    new PostgresAccountAdministration(database.settings(folder)).disable(alice);

    assertThat(registry.replace(alice, replacement, 150, 2)).isEmpty();
    assertThat(registry.replaceRecoveryCodes(alice, 2, List.of("b"))).isEmpty();
    assertThat(registry.find(alice).orElseThrow().secret().bytes()).isEqualTo(SECRET.bytes());
  }

  @Test
  void usesARecoveryCodeOnceAndOnlyForItsAccount() {
    activate(alice, "a");

    assertThat(registry.useRecoveryCode(bob, "a")).isFalse();
    assertThat(registry.useRecoveryCode(alice, "inconnu")).isFalse();
    assertThat(registry.useRecoveryCode(alice, "a")).isTrue();
    assertThat(registry.useRecoveryCode(alice, "a")).isFalse();
  }

  @Test
  void letsOnlyOneOfTwoSimultaneousRequestsSucceed() throws Exception {
    activate(alice, "a");

    assertThat(together(() -> registry.acceptStep(alice, 1, 101))).containsExactlyInAnyOrder(true, false);
    assertThat(together(() -> registry.useRecoveryCode(alice, "a"))).containsExactlyInAnyOrder(true, false);
  }

  @Test
  void neverCreatesANewKeyWhileSecretsWaitForTheOldOne() throws IOException {
    activate(alice, "a");
    Files.delete(keyFile);

    assertThatThrownBy(() -> registry.savePending(bob, OTHER)).isInstanceOf(AccountException.class)
        .hasMessageStartingWith("Clé TOTP absente");
    assertThatThrownBy(() -> registry.find(alice)).isInstanceOf(AccountException.class)
        .hasMessageStartingWith("Clé TOTP absente");
    assertThat(keyFile).doesNotExist();
  }

  @Test
  void createsANewKeyWhenOnlyPendingSecretsUsedTheLostOne() throws IOException {
    registry.savePending(alice, SECRET);
    Files.delete(keyFile);

    assertThat(registry.savePending(alice, OTHER)).isTrue();
    assertThat(registry.find(alice).orElseThrow().secret().bytes()).isEqualTo(OTHER.bytes());
  }

  @Test
  void forgetsTheRecoveryCodesWithTheirTotp() throws SQLException {
    activate(alice, "a");
    try (Connection connection = database.connect();
        Statement statement = connection.createStatement()) {
      statement.execute("DELETE FROM totp");
    }
    activate(alice, "b");

    assertThat(registry.useRecoveryCode(alice, "a")).isFalse();
  }

  @Test
  void letsARecoveryCodeInWhenTheKeyIsLost() throws IOException, NoSuchAlgorithmException {
    byte[] digest = MessageDigest.getInstance("SHA-256").digest("ABCDEFGH234567AB".getBytes());
    activate(alice, HexFormat.of().formatHex(digest));
    Files.delete(keyFile);

    assertThat(new SecondFactor(registry, Clock.systemUTC()).consume(alice, "abcd-efgh-2345-67ab")).isTrue();
  }

  @Test
  void reportsADamagedKeyWithoutQuotingIt() throws IOException {
    for (byte[] damaged : List.of("".getBytes(), "pas-une-cle!".getBytes(), "c2VjcmV0".getBytes(), new byte[] {-1, -2})) {
      Files.write(keyFile, damaged);

      assertThatThrownBy(() -> registry.savePending(alice, SECRET)).isInstanceOf(AccountException.class)
          .hasMessageStartingWith("Clé TOTP abîmée")
          .hasNoCause();
    }
  }

  private void activate(long account, String recoveryHash) {
    registry.savePending(account, SECRET);
    registry.activate(account, 1, 100, List.of(recoveryHash));
  }

  private static List<Boolean> together(Callable<Boolean> request) throws InterruptedException, ExecutionException {
    try (var threads = Executors.newFixedThreadPool(2)) {
      List<Future<Boolean>> answers = threads.invokeAll(Stream.generate(() -> request).limit(2).toList());
      return List.of(answers.get(0).get(), answers.get(1).get());
    }
  }

  private String column(String query) throws SQLException {
    try (Connection connection = database.connect();
        Statement statement = connection.createStatement();
        ResultSet found = statement.executeQuery(query)) {
      found.next();
      return new String(found.getBytes(1));
    }
  }
}
