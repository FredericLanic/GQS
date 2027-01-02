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
package com.kycox.gqs.core.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.AnalysisRequest;
import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.ProjectQueue;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.QueueAddition;
import com.kycox.gqs.core.QueueException;
import com.kycox.gqs.core.QueuedProject;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.Requester;
import com.kycox.gqs.core.Verdict;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** La boucle du worker sans attente réelle : chaque tour est écrit d'avance, puis l'arrêt est demandé. */
@Timeout(60)
class WatchQueueTest {

  private static final Duration IDLE = Duration.ofSeconds(1);
  private static final Duration OUTAGE = Duration.ofSeconds(2);
  private static final Duration DOUBLED = Duration.ofSeconds(4);

  /** Ce qui a été annoncé, dans l'ordre. */
  private final List<String> events = new ArrayList<>();
  private final List<Duration> waited = new ArrayList<>();
  /** Un tour par élément : la file, la place, puis le passage. */
  private final Deque<Turn> turns = new ArrayDeque<>();
  private Turn turn;
  private boolean stopped;
  private boolean sonarDown;

  @Test
  void doesNotStartWithoutSonar() {
    sonarDown = true;

    assertThatThrownBy(this::watch).isInstanceOf(AnalysisException.class);
    assertThat(events).isEmpty();
  }

  @Test
  void saysOnceWhyItWaits() throws Exception {
    turns.add(emptyQueue());
    turns.add(emptyQueue());
    turns.add(busy());
    turns.add(busy());
    turns.add(emptyQueue());

    watch();

    assertThat(events).containsExactly("file vide", "occupé", "file vide", "fin de la surveillance");
    assertThat(waited).containsExactly(IDLE, IDLE, IDLE, IDLE, IDLE);
  }

  @Test
  void saysAgainWhyItWaitsAfterARecordedResult() throws Exception {
    turns.add(emptyQueue());
    turns.add(recordingAResult());
    turns.add(emptyQueue());

    watch();

    assertThat(events).containsExactly("file vide", "file vide", "fin de la surveillance");
  }

  @Test
  void saysAgainWhyItWaitsAfterAnOutage() throws Exception {
    turns.add(emptyQueue());
    turns.add(failing(new AnalysisException("panne")));
    turns.add(emptyQueue());

    watch();

    assertThat(events).containsExactly("file vide", "panne 2 s", "file vide", "fin de la surveillance");
  }

  @Test
  void waitsLongerAfterEachOutageInARow() throws Exception {
    turns.add(failing(new AnalysisException("panne")));
    turns.add(busy());
    turns.add(failing(new AnalysisException("panne")));

    watch();

    assertThat(waited).containsExactly(OUTAGE, IDLE, DOUBLED);
    assertThat(events).containsSubsequence("panne 2 s", "occupé", "panne 4 s");
  }

  @Test
  void startsOverAfterARecordedResult() throws Exception {
    turns.add(failing(new AnalysisException("panne")));
    turns.add(recordingAResult());
    turns.add(failing(new AnalysisException("panne")));

    watch();

    assertThat(waited).containsExactly(OUTAGE, Duration.ZERO, OUTAGE);
  }

  @Test
  void startsOverAfterAnEmptyQueue() throws Exception {
    turns.add(failing(new AnalysisException("panne")));
    turns.add(emptyQueue());
    turns.add(failing(new AnalysisException("panne")));

    watch();

    assertThat(waited).containsExactly(OUTAGE, IDLE, OUTAGE);
  }

  @Test
  void holdsAQueueThatCannotBeReadAsAnOutage() throws Exception {
    turns.add(new Turn(true, true, null, new QueueException("file illisible", null)));

    watch();

    assertThat(events).contains("panne 2 s");
  }

  @Test
  void stopsWhenAPassIsInterrupted() throws Exception {
    turns.add(new Turn(true, true, recorded -> false, null));
    turns.add(emptyQueue());

    watch();

    assertThat(turns).hasSize(1);
    assertThat(waited).isEmpty();
  }

  @Test
  void stopsQuietlyOnAFailureDuringAnInterruption() throws Exception {
    turns.add(new Turn(true, true, recorded -> {
      stopped = true;
      throw new IllegalStateException("Shutdown in progress");
    }, null));

    watch();

    assertThat(events).containsExactly("fin de la surveillance");
  }

  @Test
  void letsADefectThrough() {
    turns.add(failing(new IllegalStateException("un défaut de GQS")));

    assertThatThrownBy(this::watch).isInstanceOf(IllegalStateException.class);
    assertThat(events).containsExactly("fin de la surveillance");
  }

  @Test
  void passesTheStopOnToTheListener() throws Exception {
    turns.add(new Turn(true, true, recorded -> false, null));
    WatchQueue watchQueue = watchQueue(notice -> {
      notice.run();
      return new Stop();
    });

    watchQueue.watch(round(), new Listener());

    assertThat(events).startsWith("arrêt");
  }

  private void watch() throws Exception {
    watchQueue(notice -> new Stop()).watch(round(), new Listener());
  }

  private WatchQueue watchQueue(Function<Runnable, WorkerStop> stops) {
    return new WatchQueue(new FakeSonar(), new FakeQueue(), new Slot(), stops,
        failure -> !(failure instanceof IllegalStateException), new WatchPauses(IDLE, OUTAGE, Duration.ofSeconds(8)));
  }

  private QueuePass round() {
    return (stopRequested, resultRecorded) -> turn.pass().run(resultRecorded);
  }

  private static Turn emptyQueue() {
    return new Turn(false, true, null, null);
  }

  private static Turn busy() {
    return new Turn(true, false, null, null);
  }

  private static Turn recordingAResult() {
    return new Turn(true, true, recorded -> {
      recorded.run();
      return true;
    }, null);
  }

  private static Turn failing(RuntimeException failure) {
    return new Turn(true, true, recorded -> {
      throw failure;
    }, null);
  }

  private interface Pass {
    boolean run(Runnable resultRecorded);
  }

  private record Turn(boolean waiting, boolean free, Pass pass, QueueException queueFailure) {
  }

  private final class Stop implements WorkerStop {

    @Override
    public boolean happened() {
      return stopped;
    }

    @Override
    public boolean requested() {
      return stopped;
    }

    @Override
    public boolean happensWithin(Duration pause) {
      waited.add(pause);
      return turns.isEmpty();
    }

    @Override
    public void close() {
      events.add("fin de la surveillance");
    }
  }

  private final class Slot implements AnalysisSlot {

    @Override
    public <T> Optional<T> ifFree(Callable<T> work) throws Exception {
      return turn.free() ? Optional.of(work.call()) : Optional.empty();
    }
  }

  private final class Listener implements WatchListener {

    @Override
    public void stopping() {
      events.add("arrêt");
    }

    @Override
    public void queueEmpty() {
      events.add("file vide");
    }

    @Override
    public void analysisBusy() {
      events.add("occupé");
    }

    @Override
    public void outage(RuntimeException failure, Duration pause) {
      events.add("panne " + pause.toSeconds() + " s");
    }
  }

  /** Regarder la file commence un tour. */
  private final class FakeQueue implements ProjectQueue {

    @Override
    public boolean hasWaiting() {
      turn = turns.remove();
      if (turn.queueFailure() != null) {
        throw turn.queueFailure();
      }
      return turn.waiting();
    }

    @Override
    public QueueAddition add(RepositoryUrl url, GitRef ref, Requester requester) {
      throw new UnsupportedOperationException();
    }

    @Override
    public Optional<QueuedProject> takeNext() {
      throw new UnsupportedOperationException();
    }

    @Override
    public void release(long id) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void recordVerdict(long id, CommitSha commit, Verdict verdict, String report) {
      throw new UnsupportedOperationException();
    }

    @Override
    public void recordFailure(long id, String reason) {
      throw new UnsupportedOperationException();
    }
  }

  private final class FakeSonar implements CodeAnalyser {

    @Override
    public void checkReady() {
      if (sonarDown) {
        throw new AnalysisException("Sonar est injoignable");
      }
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
