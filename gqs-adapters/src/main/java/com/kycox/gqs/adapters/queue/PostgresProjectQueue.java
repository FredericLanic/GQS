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

import com.kycox.gqs.adapters.database.DatabaseSettings;
import com.kycox.gqs.adapters.database.GqsDatabase;
import com.kycox.gqs.adapters.program.Runner;
import com.kycox.gqs.core.AnalysisStep;
import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.ListedRequest;
import com.kycox.gqs.core.ProjectQueue;
import com.kycox.gqs.core.QueueAddition;
import com.kycox.gqs.core.QueueException;
import com.kycox.gqs.core.QueueFullException;
import com.kycox.gqs.core.QueuedProject;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.RequestLookup;
import com.kycox.gqs.core.RequestPage;
import com.kycox.gqs.core.RequestQuota;
import com.kycox.gqs.core.RequestRemoval;
import com.kycox.gqs.core.RequestState;
import com.kycox.gqs.core.Requester;
import com.kycox.gqs.core.StepJournal;
import com.kycox.gqs.core.StepProgress;
import com.kycox.gqs.core.TrackedRequest;
import com.kycox.gqs.core.UnreadableRequestException;
import com.kycox.gqs.core.Username;
import com.kycox.gqs.core.Verdict;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * La file d'attente dans la base PostgreSQL de GQS (D68), dont Flyway tient le schéma à jour. La base n'est jointe qu'au
 * premier usage : les autres commandes de GQS n'en ont pas besoin. Une écriture prend un verrou commun à tous les
 * programmes de GQS ; une lecture ({@link #find}, {@link #findPage}, {@link #findSteps}, {@link #hasWaiting}) n'en
 * prend pas : suivre une demande ne gêne pas l'enregistrement d'un résultat.
 */
public final class PostgresProjectQueue implements ProjectQueue, RequestLookup, RequestRemoval, StepJournal {

  private static final String FIND_WAITING = """
      SELECT id FROM queued_project
      WHERE status = 'WAITING' AND lower(owner) = lower(?) AND lower(name) = lower(?) AND ref = ?
        AND account_id IS NOT DISTINCT FROM ?""";
  private static final String INSERT_WAITING = """
      INSERT INTO queued_project (owner, name, ref, account_id, status, added_at) VALUES (?, ?, ?, ?, 'WAITING', ?)
      RETURNING id""";
  /** Les demandes en attente d'un compte désactivé restent là, mais ne sont ni prises ni comptées dans la file. */
  private static final String ACTIVE_WAITING = """
      status = 'WAITING' AND NOT EXISTS (SELECT 1 FROM account
          WHERE account.id = queued_project.account_id AND account.disabled_at IS NOT NULL)""";
  private static final String HAS_WAITING = "SELECT EXISTS (SELECT 1 FROM queued_project WHERE " + ACTIVE_WAITING + ")";
  private static final String COUNT_WAITING = "SELECT count(*) FROM queued_project WHERE " + ACTIVE_WAITING;
  /** {@code added_at} se compare à la seconde : {@link GqsDatabase#toTheSecond}. */
  private static final String COUNT_OF_ACCOUNT = """
      SELECT count(*) FILTER (WHERE status = 'WAITING'),
             count(*) FILTER (WHERE left(added_at, 19) COLLATE "C" > ?)
               + (SELECT count(*) FROM removed_request WHERE account_id = ? AND left(added_at, 19) COLLATE "C" > ?)
      FROM queued_project WHERE account_id = ?""";
  /** Une demande déjà prise par le worker compte encore dans les ajouts d'un compte une fois supprimée. */
  private static final String REMEMBER_TAKEN = """
      INSERT INTO removed_request (account_id, added_at)
      SELECT account_id, added_at FROM queued_project WHERE id = ? AND account_id IS NOT NULL AND attempts > 0""";
  private static final String SELECT_REQUESTS = """
      SELECT id, owner, name, ref, status, added_at, finished_at, commit_sha, verdict, report, failure,
             started_at, runner_pid, runner_started_at,
             (SELECT username FROM account WHERE account.id = queued_project.account_id) AS added_by
      FROM queued_project""";
  /** Ce qu'un demandeur peut voir (D79) : tout, ou les demandes de son compte. Deux paramètres. */
  private static final String VISIBLE = "(? OR account_id = ?)";
  private static final String FIND_REQUEST = SELECT_REQUESTS + " WHERE id = ? AND " + VISIBLE;
  private static final String FIND_PAGE =
      SELECT_REQUESTS + " WHERE " + VISIBLE + " ORDER BY id DESC LIMIT ? OFFSET ?";
  private static final String COUNT_REQUESTS = "SELECT COUNT(*) FROM queued_project WHERE " + VISIBLE;
  private static final String FIND_STATE =
      "SELECT status, started_at, runner_pid, runner_started_at FROM queued_project WHERE id = ? AND " + VISIBLE;
  private static final String DELETE_REQUEST = "DELETE FROM queued_project WHERE id = ?";
  private static final String TAKE_NEXT = """
      UPDATE queued_project SET attempts = attempts + 1, started_at = ?, runner_pid = ?, runner_started_at = ?
      WHERE id = (SELECT id FROM queued_project WHERE\s""" + ACTIVE_WAITING + """
       ORDER BY attempts, id LIMIT 1)
      RETURNING id, owner, name, ref, attempts""";
  /** Le numéro suffit : tant que ce programme tourne, aucun autre ne porte le sien. */
  private static final String RELEASE = """
      UPDATE queued_project SET started_at = NULL, runner_pid = NULL, runner_started_at = NULL
      WHERE id = ? AND status = 'WAITING' AND runner_pid = ?""";
  private static final String RECORD_VERDICT = """
      UPDATE queued_project SET status = 'DONE', finished_at = ?, commit_sha = ?, verdict = ?, report = ?
      WHERE id = ? AND status = 'WAITING'""";
  private static final String RECORD_FAILURE = """
      UPDATE queued_project SET status = 'FAILED', finished_at = ?, failure = ?
      WHERE id = ? AND status = 'WAITING'""";

  private static final String ABANDONED = "Abandonnée après " + MAXIMUM_ATTEMPTS
      + " essais sans résultat (panne ou interruption) : ajoutez de nouveau le dépôt.";

  private final GqsDatabase database;
  private final Clock clock;
  private final int maximumWaiting;

  /** Une file sans limite, pour qui lance GQS sur ce poste. */
  public PostgresProjectQueue(DatabaseSettings settings) {
    this(settings, Integer.MAX_VALUE);
  }

  /** @param maximumWaiting le nombre de demandes en attente au-delà duquel un ajout est refusé */
  public PostgresProjectQueue(DatabaseSettings settings, int maximumWaiting) {
    this(settings, Clock.systemUTC(), maximumWaiting);
  }

  /** Pour les tests : l'heure est choisie. */
  PostgresProjectQueue(DatabaseSettings settings, Clock clock) {
    this(settings, clock, Integer.MAX_VALUE);
  }

  private PostgresProjectQueue(DatabaseSettings settings, Clock clock, int maximumWaiting) {
    this.database = new GqsDatabase(settings,
        (detail, cause) -> new QueueException("File d'attente impossible à lire ou à écrire : " + detail, cause));
    this.clock = clock;
    this.maximumWaiting = maximumWaiting;
  }

  @Override
  public QueueAddition add(RepositoryUrl url, GitRef ref, Requester requester) {
    return database.inTransaction(connection -> {
      OptionalLong waiting = findWaiting(connection, url, ref, requester);
      if (waiting.isPresent()) {
        return new QueueAddition(waiting.getAsLong(), true);
      }
      ensureWithinQuota(connection, requester);
      ensureRoom(connection);
      return new QueueAddition(insert(connection, url, ref, requester), false);
    });
  }

  @Override
  public Optional<TrackedRequest> find(long id, Requester requester) {
    return database.reading(connection -> {
      try (PreparedStatement query = connection.prepareStatement(FIND_REQUEST)) {
        query.setLong(1, id);
        bindVisible(query, 2, requester);
        try (ResultSet found = query.executeQuery()) {
          return found.next() ? Optional.of(tracked(id, found)) : Optional.empty();
        }
      }
    });
  }

  @Override
  public RequestPage findPage(int number, int size, Requester requester) {
    return database.reading(connection ->
        new RequestPage(listedPage(connection, number, size, requester), count(connection, requester)));
  }

  /**
   * Des étapes d'avant la prise viennent d'une analyse arrêtée brutalement : elles ne sont pas montrées, pas plus que
   * celles d'une demande dont on ne sait pas quand elle a été prise.
   */
  @Override
  public List<StepProgress> findSteps(long id, Requester requester) {
    return database.reading(connection -> {
      Optional<Instant> taken = takenAt(connection, id, requester);
      if (taken.isEmpty()) {
        return List.of();
      }
      return StepTable.find(connection, id).stream()
          .filter(step -> !step.startedAt().isBefore(taken.get()))
          .toList();
    });
  }

  /** Quand la demande dont les étapes se montrent a été prise : en cours ou terminée. */
  private static Optional<Instant> takenAt(Connection connection, long id, Requester requester)
      throws SQLException {
    try (PreparedStatement query = connection.prepareStatement(FIND_STATE)) {
      query.setLong(1, id);
      bindVisible(query, 2, requester);
      try (ResultSet found = query.executeQuery()) {
        if (!found.next()) {
          return Optional.empty();
        }
        if (!"WAITING".equals(found.getString("status"))) {
          return readableInstant(found.getString("started_at"));
        }
        return pending(found) instanceof RequestState.Running running
            ? Optional.of(running.startedAt())
            : Optional.empty();
      }
    }
  }

  private static Optional<Instant> readableInstant(String value) {
    try {
      return Optional.ofNullable(value).map(Instant::parse);
    } catch (DateTimeParseException damaged) {
      return Optional.empty();
    }
  }

  private static List<ListedRequest> listedPage(Connection connection, int number, int size, Requester requester)
      throws SQLException {
    try (PreparedStatement query = connection.prepareStatement(FIND_PAGE)) {
      bindVisible(query, 1, requester);
      query.setInt(3, size);
      query.setLong(4, (number - 1L) * size);
      try (ResultSet found = query.executeQuery()) {
        List<ListedRequest> requests = new ArrayList<>();
        while (found.next()) {
          requests.add(listedRequest(found));
        }
        return requests;
      }
    }
  }

  private static long count(Connection connection, Requester requester) throws SQLException {
    try (PreparedStatement query = connection.prepareStatement(COUNT_REQUESTS)) {
      bindVisible(query, 1, requester);
      try (ResultSet found = query.executeQuery()) {
        found.next();
        return found.getLong(1);
      }
    }
  }

  /** Une ligne abîmée ne doit pas cacher les autres. */
  private static ListedRequest listedRequest(ResultSet row) throws SQLException {
    long id = row.getLong("id");
    try {
      return new ListedRequest(id, Optional.of(tracked(id, row)));
    } catch (UnreadableRequestException damaged) {
      return new ListedRequest(id, Optional.empty());
    }
  }

  @Override
  public boolean hasWaiting() {
    return database.reading(connection -> {
      try (Statement query = connection.createStatement();
          ResultSet found = query.executeQuery(HAS_WAITING)) {
        return found.next() && found.getBoolean(1);
      }
    });
  }

  @Override
  public Optional<QueuedProject> takeNext() {
    return database.inTransaction(connection -> {
      for (Optional<Row> row = takeRow(connection); row.isPresent(); row = takeRow(connection)) {
        StepTable.deleteAll(connection, row.get().id());
        if (row.get().attempts() > MAXIMUM_ATTEMPTS) {
          fail(connection, row.get().id(), ABANDONED);
          continue;
        }
        try {
          return Optional.of(row.get().toProject());
        } catch (IllegalArgumentException refusal) {
          // La base a été modifiée hors de GQS : cette ligne ne doit ni être clonée, ni bloquer les autres.
          fail(connection, row.get().id(), "Demande illisible dans la file : " + refusal.getMessage());
        }
      }
      return Optional.empty();
    });
  }

  @Override
  public void release(long id) {
    database.inTransaction(connection -> {
      try (PreparedStatement update = connection.prepareStatement(RELEASE)) {
        update.setLong(1, id);
        update.setLong(2, Runner.current().pid());
        int released = update.executeUpdate();
        if (released == 1) {
          StepTable.deleteAll(connection, id);
        }
        return released;
      }
    });
  }

  @Override
  public void startStep(long requestId, AnalysisStep step) {
    database.inTransaction(connection -> {
      StepTable.start(connection, requestId, Runner.current().pid(), step, clock.instant());
      return null;
    });
  }

  @Override
  public void finishStep(long requestId) {
    database.inTransaction(connection -> {
      StepTable.finish(connection, requestId, Runner.current().pid(), clock.instant());
      return null;
    });
  }

  @Override
  public void recordVerdict(long id, CommitSha commit, Verdict verdict, String report) {
    database.inTransaction(connection -> {
      try (PreparedStatement update = connection.prepareStatement(RECORD_VERDICT)) {
        update.setString(1, clock.instant().toString());
        update.setString(2, commit.value());
        update.setString(3, verdict.name());
        update.setString(4, report);
        update.setLong(5, id);
        return finishOne(connection, update, id);
      }
    });
  }

  @Override
  public void recordFailure(long id, String reason) {
    database.inTransaction(connection -> fail(connection, id, reason));
  }

  /** Lecture et suppression d'un seul tenant : la demande ne peut pas être prise entre les deux. */
  @Override
  public RequestRemoval.Outcome remove(long id, Requester requester) {
    return database.inTransaction(connection -> {
      try (PreparedStatement query = connection.prepareStatement(FIND_STATE)) {
        query.setLong(1, id);
        bindVisible(query, 2, requester);
        try (ResultSet found = query.executeQuery()) {
          if (!found.next()) {
            return RequestRemoval.Outcome.UNKNOWN;
          }
          // Le reste de la ligne n'est pas relu : une demande abîmée doit pouvoir être supprimée.
          if (!isWaiting(found)) {
            return RequestRemoval.Outcome.NOT_WAITING;
          }
        }
      }
      rememberIfTaken(connection, id);
      delete(connection, id);
      return RequestRemoval.Outcome.REMOVED;
    });
  }

  private static boolean isWaiting(ResultSet row) throws SQLException {
    return "WAITING".equals(row.getString("status")) && pending(row) instanceof RequestState.Waiting;
  }

  private static void rememberIfTaken(Connection connection, long id) throws SQLException {
    try (PreparedStatement insertion = connection.prepareStatement(REMEMBER_TAKEN)) {
      insertion.setLong(1, id);
      insertion.executeUpdate();
    }
  }

  private static void delete(Connection connection, long id) throws SQLException {
    try (PreparedStatement deletion = connection.prepareStatement(DELETE_REQUEST)) {
      deletion.setLong(1, id);
      deletion.executeUpdate();
    }
    StepTable.deleteAll(connection, id);
  }

  /** Dans la transaction de l'ajout : deux envois simultanés ne dépassent pas le quota. */
  private void ensureWithinQuota(Connection connection, Requester requester) throws SQLException {
    Optional<RequestQuota> quota = requester.quota();
    if (quota.isEmpty()) {
      return;
    }
    String periodStart = GqsDatabase.toTheSecond(clock.instant().minus(RequestQuota.PERIOD));
    try (PreparedStatement query = connection.prepareStatement(COUNT_OF_ACCOUNT)) {
      query.setString(1, periodStart);
      bindAccount(query, 2, requester);
      query.setString(3, periodStart);
      bindAccount(query, 4, requester);
      try (ResultSet counted = query.executeQuery()) {
        counted.next();
        quota.get().ensureAllowsOneMore(counted.getLong(1), counted.getLong(2));
      }
    }
  }

  private void ensureRoom(Connection connection) throws SQLException {
    try (Statement query = connection.createStatement();
        ResultSet counted = query.executeQuery(COUNT_WAITING)) {
      counted.next();
      if (counted.getInt(1) >= maximumWaiting) {
        throw new QueueFullException(maximumWaiting);
      }
    }
  }

  /** La demande lue, vérifiée comme à la prise : la base a pu être modifiée hors de GQS. */
  private static TrackedRequest tracked(long id, ResultSet row) throws SQLException {
    try {
      QueuedProject project = new Row(id, row.getString("owner"), row.getString("name"), row.getString("ref"), 0)
          .toProject();
      return new TrackedRequest(id, project.url(), project.ref(), instant(row, "added_at"),
          Optional.ofNullable(row.getString("added_by")).map(Username::new), state(row));
    } catch (IllegalArgumentException | DateTimeParseException refusal) {
      throw new UnreadableRequestException("La demande n° " + id + " a été modifiée hors de GQS et ne peut plus être lue : "
          + "si elle attend, supprimez-la (DELETE /api/analyses/" + id + "), puis ajoutez de nouveau le dépôt.", refusal);
    }
  }

  private static RequestState state(ResultSet row) throws SQLException {
    String status = required(row, "status");
    return switch (status) {
      case "WAITING" -> pending(row);
      case "DONE" -> new RequestState.Judged(instant(row, "finished_at"), new CommitSha(required(row, "commit_sha")),
          Verdict.valueOf(required(row, "verdict")), required(row, "report"));
      case "FAILED" -> new RequestState.Failed(instant(row, "finished_at"), required(row, "failure"));
      default -> throw new IllegalArgumentException("état inconnu : " + status);
    };
  }

  /**
   * Une demande sans résultat : en cours si le programme qui l'a prise tourne encore. Des marques vides ou abîmées ne la
   * rendent pas illisible : elle attend.
   */
  private static RequestState pending(ResultSet row) throws SQLException {
    String startedAt = row.getString("started_at");
    String runnerStartedAt = row.getString("runner_started_at");
    if (startedAt == null || runnerStartedAt == null) {
      return new RequestState.Waiting();
    }
    try {
      Runner runner = new Runner(row.getLong("runner_pid"), Instant.parse(runnerStartedAt));
      return runner.isAlive() ? new RequestState.Running(Instant.parse(startedAt)) : new RequestState.Waiting();
    } catch (DateTimeParseException damaged) {
      return new RequestState.Waiting();
    }
  }

  private static Instant instant(ResultSet row, String column) throws SQLException {
    return Instant.parse(required(row, column));
  }

  private static String required(ResultSet row, String column) throws SQLException {
    String value = row.getString(column);
    if (value == null) {
      throw new IllegalArgumentException("colonne vide : " + column);
    }
    return value;
  }

  /** Une demande telle qu'elle est écrite dans la base, pas encore vérifiée. */
  private record Row(long id, String owner, String name, String ref, int attempts) {

    /** Repasse par les mêmes vérifications que la ligne de commande. */
    QueuedProject toProject() {
      return new QueuedProject(id, RepositoryUrl.parse("https://github.com/" + owner + "/" + name), new GitRef(ref));
    }
  }

  private Optional<Row> takeRow(Connection connection) throws SQLException {
    Runner runner = Runner.current();
    try (PreparedStatement update = connection.prepareStatement(TAKE_NEXT)) {
      update.setString(1, clock.instant().toString());
      update.setLong(2, runner.pid());
      update.setString(3, runner.startedAt().toString());
      try (ResultSet taken = update.executeQuery()) {
        return taken.next()
            ? Optional.of(new Row(taken.getLong("id"), taken.getString("owner"), taken.getString("name"),
                taken.getString("ref"), taken.getInt("attempts")))
            : Optional.empty();
      }
    }
  }

  private int fail(Connection connection, long id, String reason) throws SQLException {
    try (PreparedStatement update = connection.prepareStatement(RECORD_FAILURE)) {
      update.setString(1, clock.instant().toString());
      // PostgreSQL refuse le caractère nul : la raison ne serait jamais notée, et la demande reprise sans fin.
      update.setString(2, reason.replace("\0", ""));
      update.setLong(3, id);
      return finishOne(connection, update, id);
    }
  }

  /** Un résultat qui ne trouve plus sa demande serait perdu sans que personne le sache. */
  private static int finishOne(Connection connection, PreparedStatement update, long id) throws SQLException {
    int finished = update.executeUpdate();
    if (finished != 1) {
      throw new QueueException("La demande n° " + id + " n'est plus en attente : son résultat n'est pas enregistré.",
          null);
    }
    return finished;
  }

  private static OptionalLong findWaiting(Connection connection, RepositoryUrl url, GitRef ref, Requester requester)
      throws SQLException {
    try (PreparedStatement query = connection.prepareStatement(FIND_WAITING)) {
      bindTarget(query, url, ref);
      bindAccount(query, 4, requester);
      try (ResultSet found = query.executeQuery()) {
        return found.next() ? OptionalLong.of(found.getLong(1)) : OptionalLong.empty();
      }
    }
  }

  private long insert(Connection connection, RepositoryUrl url, GitRef ref, Requester requester) throws SQLException {
    try (PreparedStatement insertion = connection.prepareStatement(INSERT_WAITING)) {
      bindTarget(insertion, url, ref);
      bindAccount(insertion, 4, requester);
      insertion.setString(5, clock.instant().toString());
      try (ResultSet created = insertion.executeQuery()) {
        created.next();
        return created.getLong(1);
      }
    }
  }

  private static void bindTarget(PreparedStatement statement, RepositoryUrl url, GitRef ref) throws SQLException {
    statement.setString(1, url.owner());
    statement.setString(2, url.name());
    statement.setString(3, ref.name());
  }

  /** Les deux paramètres de {@link #VISIBLE}. */
  private static void bindVisible(PreparedStatement statement, int first, Requester requester) throws SQLException {
    statement.setBoolean(first, requester.seesEveryRequest());
    bindAccount(statement, first + 1, requester);
  }

  private static void bindAccount(PreparedStatement statement, int index, Requester requester) throws SQLException {
    OptionalLong account = requester.account();
    if (account.isPresent()) {
      statement.setLong(index, account.getAsLong());
    } else {
      statement.setNull(index, Types.BIGINT);
    }
  }
}
