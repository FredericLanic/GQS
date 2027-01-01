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

import com.kycox.gqs.adapters.account.PostgresAccountRegistry;
import com.kycox.gqs.adapters.database.DatabaseSettings;
import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.AnalysisStep;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.ListedRequest;
import com.kycox.gqs.core.QueueAddition;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.RequestPage;
import com.kycox.gqs.core.RequestRemoval;
import com.kycox.gqs.core.Requester;
import com.kycox.gqs.core.TrackedRequest;
import com.kycox.gqs.core.Username;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Qui voit et supprime quoi (D79). */
class PostgresRequestOwnershipTest {

  private static final RepositoryUrl REPOSITORY = new RepositoryUrl("owner", "repo");
  private static final Requester COMPUTER = new Requester.ThisComputer();

  @TempDir
  private Path folder;

  private TestDatabase database;
  private DatabaseSettings settings;
  private PostgresProjectQueue queue;
  private Requester alice;
  private Requester bob;
  private Requester admin;

  @BeforeEach
  void createsTheAccounts() {
    database = TestDatabase.emptied();
    settings = database.settings(folder);
    queue = new PostgresProjectQueue(settings);
    alice = new Requester.Member(register("alice", AccountRole.USER));
    bob = new Requester.Member(register("bob", AccountRole.USER));
    admin = new Requester.Administrator(register("chef", AccountRole.ADMIN));
  }

  @Test
  void givesEachAccountItsOwnWaitingRequestForTheSameRepository() {
    QueueAddition first = queue.add(REPOSITORY, GitRef.DEFAULT_BRANCH, alice);

    assertThat(queue.add(REPOSITORY, GitRef.DEFAULT_BRANCH, bob)).isEqualTo(new QueueAddition(2, false));
    assertThat(queue.add(REPOSITORY, GitRef.DEFAULT_BRANCH, admin)).isEqualTo(new QueueAddition(3, false));
    assertThat(queue.add(REPOSITORY, GitRef.DEFAULT_BRANCH, COMPUTER)).isEqualTo(new QueueAddition(4, false));
    assertThat(queue.add(REPOSITORY, GitRef.DEFAULT_BRANCH, alice))
        .isEqualTo(new QueueAddition(first.id(), true));
    assertThat(queue.add(REPOSITORY, GitRef.DEFAULT_BRANCH, COMPUTER)).isEqualTo(new QueueAddition(4, true));
  }

  @Test
  void showsAMemberOnlyItsOwnRequests() {
    addOneEach();

    RequestPage page = queue.findPage(1, 10, alice);

    assertThat(page.total()).isEqualTo(1);
    assertThat(page.requests()).extracting(ListedRequest::id).containsExactly(1L);
    assertThat(queue.find(1, alice)).isPresent();
    assertThat(queue.find(2, alice)).isEmpty();
    assertThat(queue.find(3, alice)).isEmpty();
  }

  @Test
  void showsTheAdministratorAndThisComputerEveryRequestWithWhoAddedIt() {
    addOneEach();

    for (Requester requester : List.of(admin, COMPUTER)) {
      assertThat(queue.findPage(1, 10, requester).total()).isEqualTo(3);
      assertThat(addedBy(1, requester)).contains(new Username("alice"));
      assertThat(addedBy(2, requester)).contains(new Username("bob"));
      assertThat(addedBy(3, requester)).isEmpty();
    }
  }

  @Test
  void pagesTheRequestsOfOneAccount() {
    for (String ref : new String[] {"un", "deux", "trois"}) {
      queue.add(REPOSITORY, new GitRef(ref), alice);
      queue.add(REPOSITORY, new GitRef(ref), bob);
    }

    assertThat(queue.findPage(2, 2, alice).requests()).extracting(ListedRequest::id).containsExactly(1L);
    assertThat(queue.findPage(2, 2, alice).total()).isEqualTo(3);
  }

  @Test
  void doesNotTellAMemberThatAnotherRequestIsDamaged() throws SQLException {
    addOneEach();
    execute("UPDATE queued_project SET added_at = 'hier'");

    assertThat(queue.find(2, alice)).isEmpty();
    assertThat(queue.findPage(1, 10, alice).requests()).containsExactly(new ListedRequest(1, Optional.empty()));
  }

  @Test
  void showsTheStepsOnlyToWhoSeesTheRequest() {
    queue.add(REPOSITORY, GitRef.DEFAULT_BRANCH, alice);
    queue.takeNext();
    queue.startStep(1, AnalysisStep.CLONE);

    assertThat(queue.findSteps(1, bob)).isEmpty();
    assertThat(queue.findSteps(1, alice)).hasSize(1);
    assertThat(queue.findSteps(1, admin)).hasSize(1);
  }

  @Test
  void removesForAMemberOnlyItsOwnRequest() {
    addOneEach();

    assertThat(queue.remove(2, alice)).isEqualTo(RequestRemoval.Outcome.UNKNOWN);
    assertThat(queue.remove(3, alice)).isEqualTo(RequestRemoval.Outcome.UNKNOWN);
    assertThat(queue.remove(1, alice)).isEqualTo(RequestRemoval.Outcome.REMOVED);
    assertThat(queue.remove(2, admin)).isEqualTo(RequestRemoval.Outcome.REMOVED);
    assertThat(queue.findPage(1, 10, COMPUTER).total()).isEqualTo(1);
  }

  @Test
  void doesNotTellAMemberThatAnotherRequestIsRunning() {
    queue.add(REPOSITORY, GitRef.DEFAULT_BRANCH, alice);
    queue.takeNext();

    assertThat(queue.remove(1, bob)).isEqualTo(RequestRemoval.Outcome.UNKNOWN);
  }

  /** Les demandes d'avant la version 5 du schéma n'ont pas de compte. */
  @Test
  void keepsTheRequestsMadeBeforeTheyHadAnAccount() throws SQLException {
    database = TestDatabase.emptied();
    database.migrateUpTo("4");
    execute("INSERT INTO queued_project (owner, name, ref, status, added_at) "
        + "VALUES ('owner', 'repo', 'HEAD', 'WAITING', '2026-12-31T10:00:00Z')");
    PostgresProjectQueue upgraded = new PostgresProjectQueue(settings);

    assertThat(upgraded.find(1, COMPUTER).flatMap(TrackedRequest::addedBy)).isEmpty();
    assertThat(upgraded.find(1, new Requester.Member(1))).isEmpty();
    assertThat(upgraded.add(REPOSITORY, GitRef.DEFAULT_BRANCH, COMPUTER)).isEqualTo(new QueueAddition(1, true));
  }

  private void addOneEach() {
    queue.add(REPOSITORY, GitRef.DEFAULT_BRANCH, alice);
    queue.add(REPOSITORY, GitRef.DEFAULT_BRANCH, bob);
    queue.add(REPOSITORY, GitRef.DEFAULT_BRANCH, COMPUTER);
  }

  private Optional<Username> addedBy(long id, Requester requester) {
    return queue.find(id, requester).orElseThrow().addedBy();
  }

  private long register(String name, AccountRole role) {
    return new PostgresAccountRegistry(settings).register(new Username(name), "empreinte", role);
  }

  private void execute(String sql) throws SQLException {
    try (Connection connection = database.connect();
        Statement statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }
}
