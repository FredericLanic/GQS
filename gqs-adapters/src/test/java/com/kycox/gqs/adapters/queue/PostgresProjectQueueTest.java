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

import com.kycox.gqs.adapters.database.DatabaseSettings;
import com.kycox.gqs.adapters.database.GqsDatabase;
import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.ListedRequest;
import com.kycox.gqs.core.ProjectQueue;
import com.kycox.gqs.core.QueueAddition;
import com.kycox.gqs.core.QueueException;
import com.kycox.gqs.core.QueueFullException;
import com.kycox.gqs.core.QueuedProject;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.RequestPage;
import com.kycox.gqs.core.RequestRemoval;
import com.kycox.gqs.core.RequestState;
import com.kycox.gqs.core.Requester;
import com.kycox.gqs.core.TrackedRequest;
import com.kycox.gqs.core.UnreadableRequestException;
import com.kycox.gqs.core.Verdict;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PostgresProjectQueueTest {

  private static final Requester HERE = new Requester.ThisComputer();

  private static final Instant NOW = Instant.parse("2026-12-25T10:15:30Z");
  private static final RepositoryUrl REPOSITORY = new RepositoryUrl("Owner", "Repo");

  private static final CommitSha COMMIT = new CommitSha("b9f40e4b637c21843db7714c10d32a7980e495c2");

  @TempDir
  private Path folder;

  private TestDatabase database;
  private DatabaseSettings settings;

  @BeforeEach
  void createsADatabase() {
    database = TestDatabase.emptied();
    settings = database.settings(folder);
  }

  private PostgresProjectQueue queue() {
    return new PostgresProjectQueue(settings, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  @Test
  void keepsTheRequestInASchemaCreatedOnFirstUse() throws SQLException {
    QueueAddition addition = queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);

    assertThat(addition).isEqualTo(new QueueAddition(1, false));
    try (Connection connection = database.connect();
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
    QueueAddition first = queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);

    QueueAddition second = queue().add(new RepositoryUrl("owner", "REPO"), GitRef.DEFAULT_BRANCH, HERE);

    assertThat(second).isEqualTo(new QueueAddition(first.id(), true));
  }

  @Test
  void addsAnotherRequestForAnotherReference() {
    queue().add(REPOSITORY, new GitRef("main"), HERE);

    QueueAddition otherRef = queue().add(REPOSITORY, new GitRef("Main"), HERE);

    assertThat(otherRef).isEqualTo(new QueueAddition(2, false));
  }

  @Test
  void addsAgainARequestThatIsNoLongerWaiting() throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    execute("UPDATE queued_project SET status = 'DONE'");

    QueueAddition again = queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);

    assertThat(again).isEqualTo(new QueueAddition(2, false));
  }

  @Test
  void addsOnceWhenManyRequestsArriveTogetherOnANewDatabase() throws Exception {
    List<Callable<QueueAddition>> requests =
        Collections.nCopies(8, () -> queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE));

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
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    queue().add(REPOSITORY, new GitRef("main"), HERE);

    assertThat(queue().takeNext()).contains(new QueuedProject(1, REPOSITORY, GitRef.DEFAULT_BRANCH));

    assertThat(queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE)).isEqualTo(new QueueAddition(1, true));
  }

  @Test
  void putsARequestAlreadyTriedBehindTheOthers() {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    queue().add(REPOSITORY, new GitRef("main"), HERE);

    assertThat(List.of(queue().takeNext(), queue().takeNext(), queue().takeNext()))
        .extracting(taken -> taken.orElseThrow().id()).containsExactly(1L, 2L, 1L);
  }

  @Test
  void abandonsARequestThatNeverGivesAResult() throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    for (int i = 0; i < ProjectQueue.MAXIMUM_ATTEMPTS; i++) {
      assertThat(queue().takeNext()).isPresent();
      queue().release(1);
    }
    assertThat(queue().hasWaiting()).isTrue();

    assertThat(queue().takeNext()).isEmpty();

    assertThat(queue().hasWaiting()).isFalse();
    assertThat(columns("status", "failure")).first().isEqualTo("FAILED");
    assertThat(columns("failure")).singleElement().asString().startsWith("Abandonnée après 5 essais");
  }

  @Test
  void abandonsEveryExhaustedRequestInOneTake() throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    queue().add(REPOSITORY, new GitRef("main"), HERE);
    execute("UPDATE queued_project SET attempts = 5");

    assertThat(queue().takeNext()).isEmpty();
    assertThat(queue().hasWaiting()).isFalse();
  }

  @Test
  void keepsTheVerdictAndItsReport() throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);

    queue().recordVerdict(1, COMMIT, Verdict.REJECTED, "{}");

    assertThat(queue().hasWaiting()).isFalse();
    assertThat(columns("status", "finished_at", "commit_sha", "verdict", "report", "failure"))
        .containsExactly("DONE", NOW.toString(), COMMIT.value(), "REJECTED", "{}", null);
  }

  @Test
  void keepsTheReasonOfAFailure() throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);

    queue().recordFailure(1, "Dépôt introuvable");

    assertThat(queue().hasWaiting()).isFalse();
    assertThat(columns("status", "finished_at", "verdict", "failure"))
        .containsExactly("FAILED", NOW.toString(), null, "Dépôt introuvable");
  }

  @Test
  void refusesASecondResultForTheSameRequest() throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    queue().recordFailure(1, "première raison");

    assertThatThrownBy(() -> queue().recordVerdict(1, COMMIT, Verdict.PUBLISHABLE, "{}"))
        .isInstanceOf(QueueException.class).hasMessageContaining("n° 1");

    assertThat(columns("status", "failure")).containsExactly("FAILED", "première raison");
  }

  @Test
  void setsAsideARequestModifiedOutsideGqs() throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    queue().add(REPOSITORY, new GitRef("main"), HERE);
    execute("UPDATE queued_project SET owner = '../autre' WHERE id = 1");

    assertThat(queue().takeNext()).contains(new QueuedProject(2, REPOSITORY, new GitRef("main")));

    assertThat(columns("status", "failure")).first().isEqualTo("FAILED");
  }

  @Test
  void saysARequestIsRunningWhileTheProgramThatTookItLives() {
    queue().add(REPOSITORY, new GitRef("main"), HERE);
    queue().takeNext();

    assertThat(queue().find(1, HERE))
        .contains(new TrackedRequest(1, REPOSITORY, new GitRef("main"), NOW, Optional.empty(), new RequestState.Running(NOW)));
    assertThat(queue().add(REPOSITORY, new GitRef("main"), HERE)).isEqualTo(new QueueAddition(1, true));
  }

  @Test
  void saysARequestWaitsAgainOnceTheProgramThatTookItIsDead() throws Exception {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    Path log = folder.resolve("taker.log");
    Process taker = startJava(log, QueueTaker.class, database.url(), settings.passwordFile().toString());
    try {
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
      while (!isRunning(1) && taker.isAlive() && System.nanoTime() < deadline) {
        taker.waitFor(50, TimeUnit.MILLISECONDS);
      }
      assertThat(isRunning(1)).as(new String(Files.readAllBytes(log), Charset.defaultCharset())).isTrue();
    } finally {
      taker.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
    }

    assertThat(state(1)).isEqualTo(new RequestState.Waiting());
    assertThat(queue().takeNext()).isPresent();
  }

  @Test
  void saysAReleasedRequestWaitsEvenThoughTheProgramThatTookItLives() {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    queue().takeNext();

    queue().release(1);

    assertThat(state(1)).isEqualTo(new RequestState.Waiting());
    assertThat(queue().remove(1, HERE)).isEqualTo(RequestRemoval.Outcome.REMOVED);
  }

  @Test
  void keepsAReleasedRequestBehindTheOnesTriedLess() {
    queue().add(REPOSITORY, new GitRef("un"), HERE);
    queue().add(REPOSITORY, new GitRef("deux"), HERE);
    queue().takeNext();

    queue().release(1);

    assertThat(queue().takeNext()).map(QueuedProject::id).contains(2L);
    assertThat(queue().takeNext()).map(QueuedProject::id).contains(1L);
  }

  @Test
  void doesNotReleaseARequestTakenByAnotherProgram() throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    queue().takeNext();
    long otherProgram = ProcessHandle.current().pid() + 1;
    execute("UPDATE queued_project SET runner_pid = " + otherProgram);

    queue().release(1);

    assertThat(columns("runner_pid")).containsExactly(String.valueOf(otherProgram));
  }

  @Test
  void releasesNeitherAFinishedNorAnUnknownRequest() throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    queue().takeNext();
    queue().recordFailure(1, "Dépôt introuvable");

    queue().release(1);
    queue().release(42);

    assertThat(state(1)).isEqualTo(new RequestState.Failed(NOW, "Dépôt introuvable"));
    assertThat(columns("runner_pid")).containsExactly(String.valueOf(ProcessHandle.current().pid()));
  }

  @Test
  void listsNothingInANewQueue() {
    assertThat(queue().findPage(1, 10, HERE)).isEqualTo(new RequestPage(List.of(), 0));
  }

  @Test
  void listsTheLatestRequestsFirstPageByPage() {
    queue().add(REPOSITORY, new GitRef("un"), HERE);
    queue().add(REPOSITORY, new GitRef("deux"), HERE);
    queue().add(REPOSITORY, new GitRef("trois"), HERE);

    assertThat(queue().findPage(1, 2, HERE).requests()).extracting(ListedRequest::id).containsExactly(3L, 2L);
    assertThat(queue().findPage(2, 2, HERE).requests()).extracting(ListedRequest::id).containsExactly(1L);
    assertThat(queue().findPage(3, 2, HERE)).isEqualTo(new RequestPage(List.of(), 3));
  }

  @Test
  void listsADamagedRequestWithoutHidingTheOthers() throws SQLException {
    queue().add(REPOSITORY, new GitRef("un"), HERE);
    queue().add(REPOSITORY, new GitRef("deux"), HERE);
    execute("UPDATE queued_project SET added_at = 'hier' WHERE id = 1");

    assertThat(queue().findPage(1, 10, HERE).requests()).containsExactly(
        new ListedRequest(2, queue().find(2, HERE)), new ListedRequest(1, Optional.empty()));
  }

  @Test
  void listsWhileAnotherProgramIsWriting() throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    PostgresProjectQueue reader = queue();
    reader.findPage(1, 10, HERE);

    try (Connection writer = database.connect();
        Statement statement = writer.createStatement()) {
      takeTheWriteLock(writer, statement);

      assertThat(reader.findPage(1, 10, HERE).requests()).hasSize(1);

      writer.rollback();
    }
  }

  @Test
  void removesAWaitingRequestWhichCanThenBeAddedAgain() {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);

    assertThat(queue().remove(1, HERE)).isEqualTo(RequestRemoval.Outcome.REMOVED);

    assertThat(queue().find(1, HERE)).isEmpty();
    assertThat(queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE)).isEqualTo(new QueueAddition(2, false));
  }

  @ParameterizedTest
  @ValueSource(strings = {"added_at = 'hier'", "owner = '../autre'", "runner_started_at = '2000-01-01T00:00:00Z'"})
  void removesAWaitingRequestThatIsDamagedOrWasAbandoned(String change) throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    queue().takeNext();
    execute("UPDATE queued_project SET runner_pid = -1, " + change);

    assertThat(queue().remove(1, HERE)).isEqualTo(RequestRemoval.Outcome.REMOVED);
    assertThat(queue().hasWaiting()).isFalse();
  }

  @Test
  void keepsARequestThatIsRunning() {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    queue().takeNext();

    assertThat(queue().remove(1, HERE)).isEqualTo(RequestRemoval.Outcome.NOT_WAITING);
    assertThat(isRunning(1)).isTrue();
  }

  @Test
  void keepsARequestThatIsFinished() {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    queue().recordVerdict(1, COMMIT, Verdict.REJECTED, "{}");
    queue().add(REPOSITORY, new GitRef("main"), HERE);
    queue().recordFailure(2, "Dépôt introuvable");

    assertThat(queue().remove(1, HERE)).isEqualTo(RequestRemoval.Outcome.NOT_WAITING);
    assertThat(queue().remove(2, HERE)).isEqualTo(RequestRemoval.Outcome.NOT_WAITING);
    assertThat(queue().find(1, HERE)).isPresent();
    assertThat(queue().find(2, HERE)).isPresent();
  }

  @Test
  void removesNothingForAnUnknownNumber() {
    assertThat(queue().remove(42, HERE)).isEqualTo(RequestRemoval.Outcome.UNKNOWN);
  }

  @ParameterizedTest
  @ValueSource(strings = {"runner_started_at = '2000-01-01T00:00:00Z'", "runner_pid = -1",
      "runner_started_at = 'hier'", "started_at = 'hier'", "started_at = NULL", "runner_started_at = NULL"})
  void saysARequestWaitsWhenItsMarksDoNotPointToALivingProgram(String change) throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    queue().takeNext();
    execute("UPDATE queued_project SET " + change);

    assertThat(state(1)).isEqualTo(new RequestState.Waiting());
  }

  private boolean isRunning(long id) {
    return state(id) instanceof RequestState.Running;
  }

  private RequestState state(long id) {
    return queue().find(id, HERE).orElseThrow().state();
  }

  private static Process startJava(Path log, Class<?> main, String... arguments) throws IOException {
    List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
        "-cp", System.getProperty("java.class.path"), main.getName()));
    command.addAll(List.of(arguments));
    return new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
  }

  @Test
  void findsNothingForAnUnknownNumber() {
    assertThat(queue().find(42, HERE)).isEmpty();
  }

  @Test
  void findsTheVerdictOfAJudgedRequest() {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    queue().recordVerdict(1, COMMIT, Verdict.REJECTED, "{}");

    assertThat(queue().find(1, HERE).map(TrackedRequest::state))
        .contains(new RequestState.Judged(NOW, COMMIT, Verdict.REJECTED, "{}"));
  }

  @Test
  void findsTheReasonOfAFailedRequest() {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    queue().recordFailure(1, "Dépôt introuvable");

    assertThat(queue().find(1, HERE).map(TrackedRequest::state))
        .contains(new RequestState.Failed(NOW, "Dépôt introuvable"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"owner = '../autre'", "ref = '-x'", "added_at = 'hier'", "status = 'PERDU'",
      "status = 'DONE'", "status = 'FAILED'", "status = 'FAILED', finished_at = '2026-12-26T10:00:00Z'",
      "status = 'DONE', finished_at = '2026-12-26T10:00:00Z', commit_sha = 'abc', verdict = 'REJECTED', report = '{}'",
      "status = 'DONE', finished_at = '2026-12-26T10:00:00Z', verdict = 'PARFAIT', report = '{}', "
          + "commit_sha = 'b9f40e4b637c21843db7714c10d32a7980e495c2'",
      "status = 'DONE', finished_at = '2026-12-26T10:00:00Z', verdict = 'REJECTED', "
          + "commit_sha = 'b9f40e4b637c21843db7714c10d32a7980e495c2'"})
  void reportsARequestModifiedOutsideGqsInsteadOfShowingIt(String change) throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    execute("UPDATE queued_project SET " + change);

    assertThatThrownBy(() -> queue().find(1, HERE)).isInstanceOf(UnreadableRequestException.class).hasMessageContaining("n° 1");
  }

  @Test
  void readsWhileAnotherProgramIsWriting() throws SQLException {
    PostgresProjectQueue reader = queue();
    reader.add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    reader.find(1, HERE);

    try (Connection writer = database.connect();
        Statement statement = writer.createStatement()) {
      takeTheWriteLock(writer, statement);
      long start = System.nanoTime();

      assertThat(reader.find(1, HERE)).isPresent();
      assertThat(reader.hasWaiting()).isTrue();

      // Bien avant les 10 s d'attente : la lecture n'a pas demandé le droit d'écrire.
      assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)).isLessThan(5_000);
      writer.rollback();
    }
  }

  @Test
  void createsItsTablesAgainOnceADatabaseWasRecreated() throws SQLException {
    PostgresProjectQueue reader = queue();
    reader.add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    execute("DROP SCHEMA public CASCADE");
    execute("CREATE SCHEMA public");

    assertThatThrownBy(() -> reader.find(1, HERE)).isInstanceOf(QueueException.class);
    assertThat(reader.find(1, HERE)).isEmpty();
  }

  @Test
  void reportsAWrongPasswordWithoutShowingIt() throws IOException {
    Files.writeString(settings.passwordFile(), "secret-faux");

    assertThatThrownBy(() -> queue().find(1, HERE))
        .isInstanceOf(QueueException.class)
        .hasMessageContaining("start-database")
        .hasMessageNotContaining("SQL State")
        .satisfies(failure -> assertThat(failure.getMessage()).doesNotContain("secret-faux"));
  }

  @Test
  void saysWhichScriptWritesAMissingPassword() throws IOException {
    Files.delete(settings.passwordFile());

    assertThatThrownBy(() -> queue().find(1, HERE)).isInstanceOf(QueueException.class).hasMessageContaining("start-database");
  }

  @Test
  void reportsAPasswordFileThatCannotBeRead() throws IOException {
    Files.delete(settings.passwordFile());
    Files.createDirectory(settings.passwordFile());

    assertThatThrownBy(() -> queue().find(1, HERE))
        .isInstanceOf(QueueException.class)
        .hasMessageContaining(settings.passwordFile().toString());
  }

  @Test
  void givesUpWritingWhenAnotherProgramKeepsTheLock() throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);

    try (Connection writer = database.connect();
        Statement statement = writer.createStatement()) {
      takeTheWriteLock(writer, statement);

      // 55P03 : le verrou n'a pas été obtenu à temps, avant le délai de réponse de la connexion.
      assertThatThrownBy(() -> queue().remove(1, HERE))
          .isInstanceOf(QueueException.class)
          .cause().isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("55P03"));
      writer.rollback();
    }
  }

  @Test
  void recordsAFailureWhoseReasonHoldsANulCharacter() throws SQLException {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);

    queue().recordFailure(1, "avant\0après");

    assertThat(columns("status", "failure")).containsExactly("FAILED", "avantaprès");
  }

  @Test
  void neverRemovesARequestThatIsBeingTaken() throws Exception {
    for (int i = 0; i < 10; i++) {
      long id = queue().add(REPOSITORY, new GitRef("course" + i), HERE).id();
      List<Callable<Boolean>> both = List.of(
          () -> queue().takeNext().isPresent(),
          () -> queue().remove(id, HERE) == RequestRemoval.Outcome.REMOVED);

      try (ExecutorService executor = Executors.newFixedThreadPool(both.size())) {
        List<Future<Boolean>> results = executor.invokeAll(both);
        assertThat(results.get(0).get()).isNotEqualTo(results.get(1).get());
      }
      execute("DELETE FROM queued_project");
    }
  }

  private static void takeTheWriteLock(Connection writer, Statement statement) throws SQLException {
    writer.setAutoCommit(false);
    statement.execute("SELECT pg_advisory_xact_lock(" + GqsDatabase.WRITE_LOCK + ")");
  }

  @Test
  void refusesARequestWhenTheQueueIsFull() {
    PostgresProjectQueue bounded = new PostgresProjectQueue(settings, 1);
    bounded.add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);

    assertThatThrownBy(() -> bounded.add(REPOSITORY, new GitRef("main"), HERE))
        .isInstanceOf(QueueFullException.class).hasMessageContaining("1 demandes");

    assertThat(bounded.add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE)).isEqualTo(new QueueAddition(1, true));
    bounded.recordFailure(1, "raison");
    assertThat(bounded.add(REPOSITORY, new GitRef("main"), HERE)).isEqualTo(new QueueAddition(2, false));
  }

  @Test
  void neverExceedsTheMaximumWhenRequestsArriveTogether() throws Exception {
    PostgresProjectQueue bounded = new PostgresProjectQueue(settings, 3);
    List<Callable<Boolean>> requests = new ArrayList<>();
    for (int i = 0; i < 12; i++) {
      GitRef ref = new GitRef("branche" + i);
      requests.add(() -> isAccepted(bounded, ref));
    }

    int accepted = 0;
    try (ExecutorService executor = Executors.newFixedThreadPool(requests.size())) {
      for (Future<Boolean> result : executor.invokeAll(requests)) {
        accepted += result.get() ? 1 : 0;
      }
    }

    assertThat(accepted).isEqualTo(3);
  }

  private static boolean isAccepted(PostgresProjectQueue queue, GitRef ref) {
    try {
      queue.add(REPOSITORY, ref, HERE);
      return true;
    } catch (QueueFullException full) {
      return false;
    }
  }

  @Test
  void sharesTheQueueWithAnotherProgramThatWrites() throws Exception {
    queue().add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
    Path log = folder.resolve("writer.log");
    Process writer = startJava(log, QueueWriter.class, database.url(), settings.passwordFile().toString(), "20");

    PostgresProjectQueue reader = queue();
    int added = 0;
    try {
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
      while ((writer.isAlive() || added < 20) && System.nanoTime() < deadline) {
        reader.add(REPOSITORY, new GitRef("ici" + added++), HERE);
        assertThat(reader.find(1, HERE)).isPresent();
        // Sans pause, ce programme reprendrait le droit d'écrire avant que l'autre ne l'obtienne.
        writer.waitFor(20, TimeUnit.MILLISECONDS);
      }

      assertThat(writer.waitFor(10, TimeUnit.SECONDS)).isTrue();
      assertThat(writer.exitValue()).as(new String(Files.readAllBytes(log), Charset.defaultCharset())).isZero();
      assertThat(reader.find(1 + added + 20, HERE)).isPresent();
    } finally {
      writer.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
    }
  }

  /** Les colonnes de la première demande. */
  private List<String> columns(String... names) throws SQLException {
    try (Connection connection = database.connect();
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
    try (Connection connection = database.connect();
        Statement statement = connection.createStatement()) {
      statement.executeUpdate(sql);
    }
  }
}
