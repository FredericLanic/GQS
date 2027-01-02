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
import com.kycox.gqs.core.CheckResult;
import com.kycox.gqs.core.ClonedRepository;
import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.Judgement;
import com.kycox.gqs.core.ProjectQueue;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.QueueAddition;
import com.kycox.gqs.core.QueueException;
import com.kycox.gqs.core.QueuedProject;
import com.kycox.gqs.core.RepositoryAnalysisException;
import com.kycox.gqs.core.RepositoryNotFoundException;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.Requester;
import com.kycox.gqs.core.SandboxException;
import com.kycox.gqs.core.SecretCheck;
import com.kycox.gqs.core.SecretFindings;
import com.kycox.gqs.core.Verdict;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ProcessQueueTest {

  private static final RepositoryUrl URL = new RepositoryUrl("owner", "repo");
  private static final CommitSha COMMIT = new CommitSha("0123456789012345678901234567890123456789");

  /** Ce qui a été fait et annoncé, dans l'ordre. */
  private final List<String> events = new ArrayList<>();
  private final FakeQueue queue = new FakeQueue();
  private final Listener listener = new Listener();
  private boolean sonarDown;
  private boolean interrupted;
  private boolean stopped;

  @Test
  void onlyCleansUpWhenTheQueueIsEmpty() throws IOException {
    sonarDown = true;

    assertThat(run(judged(passed()))).isTrue();
    assertThat(events).containsExactly("ménage");
  }

  @Test
  void takesNothingWhenSonarIsDown() {
    queue.add(1);
    sonarDown = true;

    assertThatThrownBy(() -> run(judged(passed()))).isInstanceOf(AnalysisException.class);
    assertThat(events).containsExactly("ménage");
  }

  @Test
  void takesNothingOnceAStopIsAsked() throws IOException {
    queue.add(1);
    stopped = true;

    assertThat(run(judged(passed()))).isFalse();
    assertThat(events).containsExactly("ménage");
  }

  @Test
  void endsWhenTheWaitingRequestWasTakenByAnotherProgram() throws IOException {
    queue.waitingButGone = true;

    assertThat(run(judged(passed()))).isTrue();
    assertThat(events).containsExactly("ménage");
  }

  @Test
  void recordsTheVerdictOfEveryRequestAfterASingleCleanup() throws IOException {
    queue.add(1);
    queue.add(2);

    assertThat(run(judged(passed()))).isTrue();
    assertThat(events).containsExactly("ménage",
        "prise 1", "verdict 1 PUBLISHABLE", "conclusion 1 Judged[verdict=PUBLISHABLE]",
        "prise 2", "verdict 2 PUBLISHABLE", "conclusion 2 Judged[verdict=PUBLISHABLE]");
  }

  @Test
  void recordsAnUncertainVerdictWhileSonarAnswers() throws IOException {
    queue.add(1);

    run(judged(uncertain()));

    assertThat(events).contains("verdict 1 UNCERTAIN");
  }

  @Test
  void recordsNoUncertainVerdictWhenSonarWentDown() {
    queue.add(1);

    assertThatThrownBy(() -> run(breakingSonar(judged(uncertain()))))
        .isInstanceOf(AnalysisException.class);
    assertThat(events).containsExactly("ménage", "prise 1", "rendue 1");
  }

  @Test
  void recordsAFailedBuildWithItsCommit() throws IOException {
    queue.add(1);

    run(project -> new JudgeRepository.Outcome.BuildFailed(COMMIT.value(), "échec du build"));

    String reason = "échec du build (commit " + COMMIT.value() + ")";
    assertThat(events).containsSubsequence("échec 1 " + reason, "conclusion 1 Failed[reason=" + reason + "]");
  }

  @Test
  void recordsTheRefusalOfARepositoryWithoutAskingSonarAgain() throws IOException {
    queue.add(1);

    run(breakingSonar(project -> {
      throw new RepositoryNotFoundException(URL, null);
    }));

    String reason = new RepositoryNotFoundException(URL, null).getMessage();
    assertThat(events).containsSubsequence("refus " + reason, "échec 1 " + reason);
  }

  @Test
  void blamesTheRepositoryWhenItsAnalysisFailsWhileSonarAnswers() throws IOException {
    queue.add(1);

    run(project -> {
      throw new RepositoryAnalysisException("scanner en échec");
    });

    assertThat(events).containsSubsequence("refus scanner en échec", "échec 1 scanner en échec");
  }

  @Test
  void givesTheRequestBackWhenItsAnalysisFailsBecauseSonarWentDown() {
    queue.add(1);

    assertThatThrownBy(() -> run(breakingSonar(project -> {
      throw new RepositoryAnalysisException("scanner en échec");
    }))).isInstanceOf(AnalysisException.class);
    assertThat(events).containsExactly("ménage", "prise 1", "refus scanner en échec", "rendue 1");
  }

  @Test
  void givesTheRequestBackAfterAnOutage() {
    queue.add(1);

    assertThatThrownBy(() -> run(project -> {
      throw new SandboxException("Docker ne répond pas", null);
    })).isInstanceOf(SandboxException.class);
    assertThat(events).containsExactly("ménage", "prise 1", "rendue 1");
  }

  @Test
  void stillThrowsTheOutageWhenTheRequestCannotBeGivenBack() {
    queue.add(1);
    queue.unreachable = true;

    assertThatThrownBy(() -> run(project -> {
      throw new SandboxException("Docker ne répond pas", null);
    })).isInstanceOf(SandboxException.class);
    assertThat(events).containsExactly("ménage", "prise 1", "non rendue 1 : file inaccessible");
  }

  @Test
  void recordsNothingAndGivesTheRequestBackWhenInterrupted() throws IOException {
    queue.add(1);
    interrupted = true;

    assertThat(run(judged(passed()))).isFalse();
    assertThat(events).containsExactly("ménage", "prise 1", "rendue 1");
  }

  @Test
  void saysThatAnAnalysisWasInterruptedEvenWhenTheStopIsNotSeenHere() throws IOException {
    queue.add(1);

    run(project -> new JudgeRepository.Outcome.Interrupted());

    assertThat(events).containsExactly("ménage", "prise 1", "conclusion 1 Interrupted[]");
  }

  private boolean run(RequestJudge judge) throws IOException {
    ProcessQueue processQueue =
        new ProcessQueue(new FakeSonar(), queue, notice -> new Signal(), () -> events.add("ménage"));
    return processQueue.run(judge, listener, () -> stopped);
  }

  private RequestJudge breakingSonar(RequestJudge judge) {
    return project -> {
      sonarDown = true;
      return judge.judge(project);
    };
  }

  private static RequestJudge judged(Judgement judgement) {
    return project -> new JudgeRepository.Outcome.Judged(
        new ClonedRepository(project.url(), COMMIT, Path.of("clone")), judgement, "rapport");
  }

  private static Judgement passed() {
    return new Judgement(List.of(SecretCheck.evaluate(SecretFindings.none(1))));
  }

  private static Judgement uncertain() {
    CheckResult check = SecretCheck.notEvaluated("recherche impossible");
    return new Judgement(List.of(check));
  }

  private final class Signal implements StopSignal {

    @Override
    public boolean happened() {
      return interrupted;
    }

    @Override
    public void close() {
      // Rien à retirer.
    }
  }

  private final class Listener implements QueueListener {

    @Override
    public void requestTaken(QueuedProject project) {
      events.add("prise " + project.id());
    }

    @Override
    public void repositoryRefused(String reason) {
      events.add("refus " + reason);
    }

    @Override
    public void requestNotReleased(QueuedProject project, QueueException refusal) {
      events.add("non rendue " + project.id() + " : " + refusal.getMessage());
    }

    @Override
    public void requestConcluded(QueuedProject project, ProcessQueue.Conclusion conclusion) {
      events.add("conclusion " + project.id() + " " + conclusion);
    }
  }

  private final class FakeQueue implements ProjectQueue {

    private final Deque<QueuedProject> waiting = new ArrayDeque<>();
    private boolean waitingButGone;
    private boolean unreachable;

    private void add(long id) {
      waiting.add(new QueuedProject(id, URL, GitRef.DEFAULT_BRANCH));
    }

    @Override
    public QueueAddition add(RepositoryUrl url, GitRef ref, Requester requester) {
      throw new UnsupportedOperationException();
    }

    @Override
    public boolean hasWaiting() {
      return waitingButGone || !waiting.isEmpty();
    }

    @Override
    public Optional<QueuedProject> takeNext() {
      return Optional.ofNullable(waiting.poll());
    }

    @Override
    public void release(long id) {
      if (unreachable) {
        throw new QueueException("file inaccessible", null);
      }
      events.add("rendue " + id);
    }

    @Override
    public void recordVerdict(long id, CommitSha commit, Verdict verdict, String report) {
      events.add("verdict " + id + " " + verdict);
    }

    @Override
    public void recordFailure(long id, String reason) {
      events.add("échec " + id + " " + reason);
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
      // Rien à arrêter.
    }
  }
}
