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

import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.QueueAddition;
import com.kycox.gqs.core.QueueException;
import com.kycox.gqs.core.QueuedProject;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.Verdict;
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
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteProjectQueueTest {

  private static final Instant NOW = Instant.parse("2026-12-25T10:15:30Z");
  private static final RepositoryUrl REPOSITORY = new RepositoryUrl("Owner", "Repo");

  private static final CommitSha COMMIT = new CommitSha("b9f40e4b637c21843db7714c10d32a7980e495c2");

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
    execute("UPDATE queued_project SET status = 'DONE'");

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
  void hasNothingToGiveWhenEmpty() {
    assertThat(queue().hasWaiting()).isFalse();
    assertThat(queue().takeNext()).isEmpty();
  }

  @Test
  void givesTheOldestRequestWhichKeepsWaitingUntilItsResult() {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH);
    queue().add(REPOSITORY, new GitRef("main"));

    assertThat(queue().takeNext()).contains(new QueuedProject(1, REPOSITORY, GitRef.DEFAULT_BRANCH));

    assertThat(queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH)).isEqualTo(new QueueAddition(1, true));
  }

  @Test
  void putsARequestAlreadyTriedBehindTheOthers() {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH);
    queue().add(REPOSITORY, new GitRef("main"));

    assertThat(List.of(queue().takeNext(), queue().takeNext(), queue().takeNext()))
        .extracting(taken -> taken.orElseThrow().id()).containsExactly(1L, 2L, 1L);
  }

  @Test
  void keepsTheVerdictAndItsReport() throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH);

    queue().recordVerdict(1, COMMIT, Verdict.REJECTED, "{}");

    assertThat(queue().hasWaiting()).isFalse();
    assertThat(columns("status", "finished_at", "commit_sha", "verdict", "report", "failure"))
        .containsExactly("DONE", NOW.toString(), COMMIT.value(), "REJECTED", "{}", null);
  }

  @Test
  void keepsTheReasonOfAFailure() throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH);

    queue().recordFailure(1, "Dépôt introuvable");

    assertThat(queue().hasWaiting()).isFalse();
    assertThat(columns("status", "finished_at", "verdict", "failure"))
        .containsExactly("FAILED", NOW.toString(), null, "Dépôt introuvable");
  }

  @Test
  void refusesASecondResultForTheSameRequest() throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH);
    queue().recordFailure(1, "première raison");

    assertThatThrownBy(() -> queue().recordVerdict(1, COMMIT, Verdict.PUBLISHABLE, "{}"))
        .isInstanceOf(QueueException.class).hasMessageContaining("n° 1");

    assertThat(columns("status", "failure")).containsExactly("FAILED", "première raison");
  }

  @Test
  void setsAsideARequestModifiedOutsideGqs() throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH);
    queue().add(REPOSITORY, new GitRef("main"));
    execute("UPDATE queued_project SET owner = '../autre' WHERE id = 1");

    assertThat(queue().takeNext()).contains(new QueuedProject(2, REPOSITORY, new GitRef("main")));

    assertThat(columns("status", "failure")).first().isEqualTo("FAILED");
  }

  @Test
  void keepsTheRequestsOfTheFirstVersionOfTheDatabase() throws SQLException, IOException {
    Files.createDirectories(database().getParent());
    Flyway.configure().dataSource("jdbc:sqlite:" + database(), null, null)
        .locations("classpath:com/kycox/gqs/adapters/queue/migration").target("1").load().migrate();
    execute("INSERT INTO queued_project (owner, name, ref, status, added_at) "
        + "VALUES ('Owner', 'Repo', 'HEAD', 'WAITING', '2026-12-25T10:15:30Z')");

    assertThat(queue().takeNext()).contains(new QueuedProject(1, REPOSITORY, GitRef.DEFAULT_BRANCH));
  }

  /** Les colonnes de la première demande. */
  private List<String> columns(String... names) throws SQLException {
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database());
        Statement query = connection.createStatement();
        ResultSet row = query.executeQuery("SELECT * FROM queued_project ORDER BY id")) {
      row.next();
      List<String> values = new ArrayList<>();
      for (String name : names) {
        values.add(row.getString(name));
      }
      return values;
    }
  }

  private void execute(String sql) throws SQLException {
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database());
        Statement statement = connection.createStatement()) {
      statement.executeUpdate(sql);
    }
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
