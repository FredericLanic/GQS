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

import com.kycox.gqs.core.AnalysisStep;
import com.kycox.gqs.core.StepProgress;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** La table des étapes de l'analyse en cours. Chaque appel travaille dans la connexion, et la transaction, de la file. */
final class StepTable {

  /** Seul le programme qui a pris la demande, et ne l'a pas rendue, peut y noter une étape. */
  private static final String INSERT = """
      INSERT INTO analysis_step (request_id, step, started_at)
      SELECT id, ?, ? FROM queued_project WHERE id = ? AND status = 'WAITING' AND runner_pid = ?""";
  private static final String FINISH = """
      UPDATE analysis_step SET finished_at = ?
      WHERE finished_at IS NULL AND request_id =
        (SELECT id FROM queued_project WHERE id = ? AND status = 'WAITING' AND runner_pid = ?)""";
  private static final String SELECT =
      "SELECT step, started_at, finished_at FROM analysis_step WHERE request_id = ? ORDER BY id";
  private static final String DELETE = "DELETE FROM analysis_step WHERE request_id = ?";

  private StepTable() {
  }

  static void start(Connection connection, long requestId, long runnerPid, AnalysisStep step, Instant now)
      throws SQLException {
    finish(connection, requestId, runnerPid, now);
    try (PreparedStatement insertion = connection.prepareStatement(INSERT)) {
      insertion.setString(1, step.name());
      insertion.setString(2, now.toString());
      insertion.setLong(3, requestId);
      insertion.setLong(4, runnerPid);
      insertion.executeUpdate();
    }
  }

  static void finish(Connection connection, long requestId, long runnerPid, Instant now) throws SQLException {
    try (PreparedStatement update = connection.prepareStatement(FINISH)) {
      update.setString(1, now.toString());
      update.setLong(2, requestId);
      update.setLong(3, runnerPid);
      update.executeUpdate();
    }
  }

  static List<StepProgress> find(Connection connection, long requestId) throws SQLException {
    try (PreparedStatement query = connection.prepareStatement(SELECT)) {
      query.setLong(1, requestId);
      try (ResultSet found = query.executeQuery()) {
        List<StepProgress> steps = new ArrayList<>();
        while (found.next()) {
          read(found).ifPresent(steps::add);
        }
        return steps;
      }
    }
  }

  static void deleteAll(Connection connection, long requestId) throws SQLException {
    try (PreparedStatement deletion = connection.prepareStatement(DELETE)) {
      deletion.setLong(1, requestId);
      deletion.executeUpdate();
    }
  }

  /** Vide si la ligne a été modifiée hors de GQS : une étape perdue ne doit pas cacher la demande. */
  private static Optional<StepProgress> read(ResultSet row) throws SQLException {
    String finishedAt = row.getString("finished_at");
    try {
      return Optional.of(new StepProgress(AnalysisStep.valueOf(row.getString("step")),
          Instant.parse(row.getString("started_at")), Optional.ofNullable(finishedAt).map(Instant::parse)));
    } catch (IllegalArgumentException | DateTimeParseException damaged) {
      return Optional.empty();
    }
  }
}
