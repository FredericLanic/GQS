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

import com.kycox.gqs.adapters.database.DatabaseSettings;
import com.kycox.gqs.core.AnalysisStep;
import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.Requester;
import com.kycox.gqs.core.StepProgress;
import com.kycox.gqs.core.Verdict;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Les étapes des analyses, dans la file PostgreSQL. */
class PostgresStepJournalTest {

  private static final Requester HERE = new Requester.ThisComputer();

  private static final Instant START = Instant.parse("2026-12-29T10:00:00Z");

  @TempDir
  private Path folder;

  private TestDatabase database;
  private DatabaseSettings settings;

  @BeforeEach
  void takesARequestInANewDatabase() {
    database = TestDatabase.emptied();
    settings = database.settings(folder);
    at(0).add(new RepositoryUrl("owner", "repo"), GitRef.DEFAULT_BRANCH, HERE);
    at(0).takeNext();
  }

  @Test
  void givesTheStepsInOrderEvenWhenOneComesBack() {
    at(1).startStep(1, AnalysisStep.DEPENDENCIES);
    at(5).finishStep(1);
    at(6).startStep(1, AnalysisStep.BUILD);
    at(8).finishStep(1);
    at(9).startStep(1, AnalysisStep.DEPENDENCIES);

    assertThat(at(10).findSteps(1, HERE)).containsExactly(
        finished(AnalysisStep.DEPENDENCIES, 1, 5), finished(AnalysisStep.BUILD, 6, 8),
        new StepProgress(AnalysisStep.DEPENDENCIES, second(9), Optional.empty()));
  }

  @Test
  void finishesTheStepThatWasLeftOpenWhenAnotherStarts() {
    at(1).startStep(1, AnalysisStep.CLONE);
    at(4).startStep(1, AnalysisStep.BUILD);

    assertThat(at(5).findSteps(1, HERE)).containsExactly(
        finished(AnalysisStep.CLONE, 1, 4), new StepProgress(AnalysisStep.BUILD, second(4), Optional.empty()));
  }

  @Test
  void forgetsTheStepsOfAReleasedRequest() throws SQLException {
    at(1).startStep(1, AnalysisStep.CLONE);

    at(2).release(1);
    at(3).startStep(1, AnalysisStep.BUILD);

    assertThat(at(4).findSteps(1, HERE)).isEmpty();
    assertThat(storedSteps()).isZero();
  }

  @Test
  void keepsTheStepsOfAJudgedRequest() {
    at(1).startStep(1, AnalysisStep.CLONE);
    at(2).finishStep(1);

    at(3).recordVerdict(1, new CommitSha("b9f40e4b637c21843db7714c10d32a7980e495c2"), Verdict.REJECTED, "{}");

    assertThat(at(4).findSteps(1, HERE)).containsExactly(finished(AnalysisStep.CLONE, 1, 2));
  }

  @Test
  void keepsTheStepsOfAFailedRequest() {
    at(1).startStep(1, AnalysisStep.CLONE);

    at(2).recordFailure(1, "Dépôt introuvable");

    assertThat(at(3).findSteps(1, HERE))
        .containsExactly(new StepProgress(AnalysisStep.CLONE, second(1), Optional.empty()));
  }

  @ParameterizedTest
  @ValueSource(strings = {"started_at = NULL", "started_at = 'hier'"})
  void hidesTheStepsOfAFinishedRequestThatWasTakenAtAnUnknownTime(String change) throws SQLException {
    at(1).startStep(1, AnalysisStep.CLONE);
    at(2).recordFailure(1, "Dépôt introuvable");

    execute("UPDATE queued_project SET " + change);

    assertThat(at(3).findSteps(1, HERE)).isEmpty();
  }

  @Test
  void hidesThenForgetsTheStepsLeftByAKilledProgram() throws SQLException {
    at(1).startStep(1, AnalysisStep.CLONE);
    execute("UPDATE queued_project SET runner_pid = -1");

    assertThat(at(2).findSteps(1, HERE)).isEmpty();
    at(3).takeNext();

    assertThat(at(4).findSteps(1, HERE)).isEmpty();
    assertThat(storedSteps()).isZero();
  }

  @Test
  void forgetsTheStepsOfARemovedRequest() throws SQLException {
    at(1).startStep(1, AnalysisStep.CLONE);
    execute("UPDATE queued_project SET runner_pid = -1");

    at(2).remove(1, HERE);

    assertThat(storedSteps()).isZero();
  }

  /** Un ancien GQS prend la demande sans effacer les étapes d'une analyse tuée avant lui. */
  @Test
  void hidesTheStepsFromBeforeTheRequestWasTaken() throws SQLException {
    at(1).startStep(1, AnalysisStep.CLONE);
    execute("UPDATE queued_project SET started_at = '" + second(5) + "'");

    assertThat(at(6).findSteps(1, HERE)).isEmpty();
  }

  @Test
  void notesNothingForARequestTakenByAnotherProgram() throws SQLException {
    execute("UPDATE queued_project SET runner_pid = " + (ProcessHandle.current().pid() + 1));

    at(1).startStep(1, AnalysisStep.CLONE);

    assertThat(storedSteps()).isZero();
  }

  @Test
  void hasNoStepForAnUnknownRequest() {
    at(1).startStep(42, AnalysisStep.CLONE);

    assertThat(at(2).findSteps(42, HERE)).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"step = 'CAFE'", "started_at = 'hier'", "finished_at = 'demain'"})
  void skipsADamagedStepWithoutHidingTheOthers(String change) throws SQLException {
    at(1).startStep(1, AnalysisStep.CLONE);
    at(2).startStep(1, AnalysisStep.BUILD);
    execute("UPDATE analysis_step SET " + change + " WHERE id = 1");

    assertThat(at(3).findSteps(1, HERE)).containsExactly(new StepProgress(AnalysisStep.BUILD, second(2), Optional.empty()));
  }

  private PostgresProjectQueue at(int seconds) {
    return new PostgresProjectQueue(settings, Clock.fixed(second(seconds), ZoneOffset.UTC));
  }

  private static Instant second(int seconds) {
    return START.plusSeconds(seconds);
  }

  private static StepProgress finished(AnalysisStep step, int start, int end) {
    return new StepProgress(step, second(start), Optional.of(second(end)));
  }

  private void execute(String sql) throws SQLException {
    try (Connection connection = connect(); Statement statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }

  private int storedSteps() throws SQLException {
    try (Connection connection = connect(); Statement query = connection.createStatement();
        ResultSet counted = query.executeQuery("SELECT count(*) FROM analysis_step")) {
      counted.next();
      return counted.getInt(1);
    }
  }

  private Connection connect() throws SQLException {
    return database.connect();
  }
}
