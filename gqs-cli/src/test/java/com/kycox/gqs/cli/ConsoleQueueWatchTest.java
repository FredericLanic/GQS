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
package com.kycox.gqs.cli;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.adapters.queue.PostgresProjectQueue;
import com.kycox.gqs.adapters.queue.TestDatabase;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.AnalysisRequest;
import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.QueueException;
import com.kycox.gqs.core.RepositoryFetchException;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.Requester;
import com.kycox.gqs.core.SandboxException;
import com.kycox.gqs.core.analysis.WatchPauses;
import com.kycox.gqs.core.analysis.WatchQueue;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;
import picocli.CommandLine.Command;

/** La boucle du worker, avec des passages écrits d'avance et des attentes très courtes. */
@Timeout(60)
class ConsoleQueueWatchTest {

  private static final Requester HERE = new Requester.ThisComputer();

  private static final RepositoryUrl REPOSITORY = new RepositoryUrl("owner", "repo");
  private static final WatchPauses SHORT =
      new WatchPauses(Duration.ofMillis(1), Duration.ofMillis(1), Duration.ofMillis(4));

  @TempDir
  private Path folder;

  private final StringWriter out = new StringWriter();
  private final StringWriter err = new StringWriter();
  /** Ce que fait chaque passage, dans l'ordre. */
  private final Deque<ConsoleQueueWatch.Pass> passes = new ArrayDeque<>();
  private Runnable sonar = () -> { };
  private WatchPauses pauses = SHORT;
  private PostgresProjectQueue queue;
  private AnalysisLock lock;
  private Interruption stop;

  @BeforeEach
  void addARequest() {
    queue = new PostgresProjectQueue(TestDatabase.emptied().settings(folder));
    lock = new AnalysisLock(folder.resolve("analyse.lock"));
    queue.add(REPOSITORY, GitRef.DEFAULT_BRANCH, HERE);
  }

  @Test
  void waitsForTheNextRequestWithTheLockFreeAndSaysItOnce() throws Exception {
    passes.add(this::judgeEverything);
    passes.add(this::interrupt);
    Thread visitor = Thread.ofVirtual().start(() -> {
      awaitOutput(ConsoleQueueWatch.IDLE);
      assertThatTheLockIsFree();
      queue.add(REPOSITORY, new GitRef("main"), HERE);
    });

    watch();
    visitor.join();

    assertThat(passes).isEmpty();
    assertThat(out.toString().lines()).containsExactly("Résultat enregistré : n° 1", ConsoleQueueWatch.IDLE);
    assertThat(err.toString()).isEqualToIgnoringNewLines("Arrêt du worker.");
  }

  @Test
  void triesAgainAfterEachKindOfOutage() throws Exception {
    passes.add(failing(new RepositoryFetchException("Clone impossible", null)));
    passes.add(failing(new SandboxException("Docker absent", null)));
    passes.add(failing(new AnalysisException("Sonar est injoignable")));
    passes.add(failing(new QueueException("File occupée", null)));
    passes.add(this::interrupt);

    watch();

    assertThat(passes).isEmpty();
    assertThat(err.toString()).contains("Clone impossible", "Docker absent", "Vérifiez que Docker tourne",
        "Sonar est injoignable", "File occupée", "Panne : nouvel essai dans 0 s.");
  }

  @Test
  void waitsLongerAfterEachOutageUntilAResultIsRecorded() throws Exception {
    pauses = new WatchPauses(Duration.ofMillis(1), Duration.ofSeconds(1), Duration.ofSeconds(2));
    ConsoleQueueWatch.Pass outage = failing(new AnalysisException("Sonar est injoignable"));
    passes.add(outage);
    passes.add(outage);
    passes.add((console, stopped, results) -> {
      results.accept("n° 1");
      return outage.run(console, stopped, results);
    });
    passes.add(this::interrupt);

    watch();

    assertThat(err.toString().lines().filter(line -> line.startsWith("Panne"))).containsExactly(
        "Panne : nouvel essai dans 1 s.", "Panne : nouvel essai dans 2 s.", "Panne : nouvel essai dans 1 s.");
  }

  @Test
  void waitsItsTurnWhileAnotherAnalysisRuns() throws Exception {
    passes.add(this::interrupt);
    Thread watching = lockedWhile(() -> {
      Thread thread = Thread.ofVirtual().start(this::watch);
      awaitOutput(ConsoleQueueWatch.BUSY);
      assertThat(passes).as("aucun passage pendant l'autre analyse").hasSize(1);
      return thread;
    });

    watching.join();

    assertThat(passes).isEmpty();
    assertThat(out.toString()).containsOnlyOnce(ConsoleQueueWatch.BUSY);
  }

  @Test
  void doesNotTakeAFailureDuringAnInterruptionForAnOutage() {
    passes.add((console, stopped, results) -> {
      stop.hook().run();
      throw new RepositoryFetchException("Clone impossible", null);
    });
    passes.add(ConsoleQueueWatchTest::unexpectedPass);

    watch();

    assertThat(passes).hasSize(1);
    assertThat(err.toString()).doesNotContain("Panne");
  }

  /** Pendant un vrai arrêt, Java refuse les nouveaux guetteurs par une IllegalStateException. */
  @Test
  void doesNotTakeAnErrorDuringAnInterruptionForADefect() {
    passes.add((console, stopped, results) -> {
      assertThat(stopped.getAsBoolean()).isFalse();
      stop.hook().run();
      assertThat(stopped.getAsBoolean()).isTrue();
      throw new IllegalStateException("Shutdown in progress");
    });

    watch();

    assertThat(err.toString()).doesNotContain("Panne", "Shutdown");
  }

  @Test
  void stopsAtOnceWhenInterruptedDuringAPause() {
    pauses = new WatchPauses(Duration.ofDays(1), Duration.ofDays(1), Duration.ofDays(1));
    passes.add(failing(new AnalysisException("Sonar est injoignable")));
    passes.add(ConsoleQueueWatchTest::unexpectedPass);
    Thread.ofVirtual().start(() -> {
      awaitError("Panne");
      stop.hook().run();
    });

    watch();

    assertThat(passes).hasSize(1);
  }

  @Test
  void stopsOnAnUnexpectedError() {
    passes.add(failing(new IllegalStateException("un défaut de GQS")));

    assertThatThrownBy(this::watchOrFail).isInstanceOf(IllegalStateException.class);

    assertThatTheLockIsFree();
  }

  @Test
  void refusesToStartWhenSonarIsNotReady() {
    sonar = () -> {
      throw new AnalysisException("Jeton Sonar absent");
    };
    passes.add(ConsoleQueueWatchTest::unexpectedPass);

    assertThatThrownBy(this::watchOrFail).hasMessage("Jeton Sonar absent");

    assertThat(passes).hasSize(1);
  }

  private void watch() {
    try {
      assertThat(watchOrFail()).isEqualTo(1);
    } catch (Exception e) {
      throw new AssertionError(e);
    }
  }

  private int watchOrFail() throws Exception {
    CommandLine console = new CommandLine(new Silent()).setOut(new PrintWriter(out, true))
        .setErr(new PrintWriter(err, true));
    WatchQueue watchQueue = new WatchQueue(new CheckedSonar(), queue, lock, notice -> {
      stop = Interruption.watch(notice);
      return stop;
    }, ExpectedFailures::include, pauses);
    return new ConsoleQueueWatch(watchQueue,
        (line, stopped, results) -> passes.remove().run(line, stopped, results)).run(console);
  }

  private boolean judgeEverything(CommandLine console, BooleanSupplier stopped, Consumer<String> results) {
    queue.takeNext().ifPresent(project -> {
      queue.recordFailure(project.id(), "Dépôt introuvable");
      results.accept("n° " + project.id());
    });
    return true;
  }

  private boolean interrupt(CommandLine console, BooleanSupplier stopped, Consumer<String> results) {
    stop.hook().run();
    return false;
  }

  private static ConsoleQueueWatch.Pass failing(RuntimeException error) {
    return (console, stopped, results) -> {
      throw error;
    };
  }

  private static boolean unexpectedPass(CommandLine console, BooleanSupplier stopped, Consumer<String> results) {
    throw new AssertionError("Le worker ne devait plus rien prendre.");
  }

  private <T> T lockedWhile(Callable<T> work) throws Exception {
    return lock.ifFree(work).orElseThrow();
  }

  private void assertThatTheLockIsFree() {
    try {
      assertThat(lock.ifFree(() -> "libre")).contains("libre");
    } catch (Exception e) {
      throw new AssertionError(e);
    }
  }

  private void awaitOutput(String text) {
    await(out, text);
  }

  private void awaitError(String text) {
    await(err, text);
  }

  private static void await(StringWriter console, String text) {
    try {
      while (!console.toString().contains(text)) {
        Thread.sleep(5);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  @Command
  private static final class Silent {
  }

  private final class CheckedSonar implements CodeAnalyser {

    @Override
    public void checkReady() {
      sonar.run();
    }

    @Override
    public QualityReport analyse(AnalysisRequest request) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void cancel() {
      throw new UnsupportedOperationException();
    }
  }
}
