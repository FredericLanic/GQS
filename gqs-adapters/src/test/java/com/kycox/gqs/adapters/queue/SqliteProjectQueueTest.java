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
package com.kycox.gqs.adapters.queue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.QueueAddition;
import com.kycox.gqs.core.QueueException;
import com.kycox.gqs.core.RepositoryUrl;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteProjectQueueTest {

  private static final Instant NOW = Instant.parse("2026-12-25T10:15:30Z");
  private static final RepositoryUrl REPOSITORY = new RepositoryUrl("Owner", "Repo");

  @TempDir
  private Path folder;

  private Path database() {
    return folder.resolve("gqs").resolve("queue.db");
  }

  private SqliteProjectQueue queue() {
    return new SqliteProjectQueue(database(), Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void keepsTheRequestInAFileCreatedOnFirstUse() throws SQLException {
    QueueAddition addition = queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH);

    assertThat(addition).isEqualTo(new QueueAddition(1, false));
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database());
        Statement query = connection.createStatement();
        ResultSet row = query.executeQuery("SELECT owner, name, ref, status, added_at FROM queued_project")) {
      assertThat(row.next()).isTrue();
      assertThat(row.getString("owner")).isEqualTo("Owner");
      assertThat(row.getString("name")).isEqualTo("Repo");
      assertThat(row.getString("ref")).isEqualTo("HEAD");
      assertThat(row.getString("status")).isEqualTo("WAITING");
      assertThat(row.getString("added_at")).isEqualTo(NOW.toString());
      assertThat(row.next()).isFalse();
    }
  }

  @Test
  void doesNotAddTwiceTheSameWaitingRepositoryWhateverItsCase() {
    QueueAddition first = queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH);

    QueueAddition second = queue().add(new RepositoryUrl("owner", "REPO"), GitRef.DEFAULT_BRANCH);

    assertThat(second).isEqualTo(new QueueAddition(first.id(), true));
  }

  @Test
  void addsAnotherRequestForAnotherReference() {
    queue().add(REPOSITORY, new GitRef("main"));

    QueueAddition otherRef = queue().add(REPOSITORY, new GitRef("Main"));

    assertThat(otherRef).isEqualTo(new QueueAddition(2, false));
  }

  @Test
  void addsAgainARequestThatIsNoLongerWaiting() throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH);
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database());
        Statement update = connection.createStatement()) {
      update.executeUpdate("UPDATE queued_project SET status = 'DONE'");
    }

    QueueAddition again = queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH);

    assertThat(again).isEqualTo(new QueueAddition(2, false));
  }

  @Test
  void addsOnceWhenManyRequestsArriveTogetherOnANewDatabase() throws Exception {
    List<Callable<QueueAddition>> requests =
        Collections.nCopies(8, () -> queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH));

    List<QueueAddition> additions = new ArrayList<>();
    try (ExecutorService executor = Executors.newFixedThreadPool(requests.size())) {
      for (Future<QueueAddition> result : executor.invokeAll(requests)) {
        additions.add(result.get());
      }
    }

    assertThat(additions).extracting(QueueAddition::id).containsOnly(1L);
    assertThat(additions).filteredOn(addition -> !addition.alreadyWaiting()).hasSize(1);
  }

  @Test
  void reportsADatabaseThatCannotBeRead() throws IOException {
    Files.createDirectories(database().getParent());
    Files.writeString(database(), "ce fichier n'est pas une base SQLite, et il est assez long pour le montrer");

    assertThatThrownBy(() -> queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH))
        .isInstanceOf(QueueException.class)
        .hasMessageContaining(database().toString());
  }
}
