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

import com.kycox.gqs.adapters.queue.TestDatabase;
import com.kycox.gqs.core.login.Attempts;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PostgresAttemptStoreTest {

  private static final Instant NOW = Instant.parse("2027-01-01T10:00:00.123Z");
  private static final Attempts FIRST = new Attempts(1, NOW, NOW.plusSeconds(1));

  @TempDir
  private Path folder;

  private PostgresAttemptStore store;

  @BeforeEach
  void emptyTheDatabase() {
    store = new PostgresAttemptStore(TestDatabase.emptied().settings(folder));
  }

  @Test
  void givesBackTheCounterThatWasThereBefore() {
    assertThat(store.update("alice", before -> FIRST)).isEmpty();

    assertThat(store.update("alice", before -> FIRST)).contains(FIRST);
    assertThat(store.update("bob", before -> FIRST)).isEmpty();
  }

  @Test
  void forgetsOneCounter() {
    store.update("alice", before -> FIRST);

    store.forget("alice");

    assertThat(store.update("alice", before -> FIRST)).isEmpty();
  }

  @Test
  void forgetsEveryCounter() {
    store.update("alice", before -> FIRST);
    store.update("bob", before -> FIRST);

    store.forgetAll();

    assertThat(store.update("alice", before -> FIRST)).isEmpty();
    assertThat(store.update("bob", before -> FIRST)).isEmpty();
  }

  @Test
  void forgetsOnlyTheOldCounters() {
    store.update("alice", before -> FIRST);
    store.update("bob", before -> new Attempts(1, NOW.plusSeconds(60), NOW));

    store.forgetOlderThan(NOW.plusSeconds(30));

    assertThat(store.update("alice", before -> FIRST)).isEmpty();
    assertThat(store.update("bob", before -> FIRST)).isPresent();
  }

  @Test
  void countsEverySimultaneousAttempt() throws Exception {
    Callable<Object> attempt = () -> store.update("alice",
        before -> new Attempts(before.map(Attempts::count).orElse(0) + 1, NOW, NOW));

    try (var threads = Executors.newFixedThreadPool(8)) {
      List<Future<Object>> done = threads.invokeAll(Stream.generate(() -> attempt).limit(8).toList());
      for (Future<Object> answer : done) {
        answer.get();
      }
    }

    assertThat(store.update("alice", before -> FIRST)).map(Attempts::count).contains(8);
  }
}
