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

import com.kycox.gqs.adapters.account.PostgresAccountAdministration;
import com.kycox.gqs.adapters.account.PostgresAccountRegistry;
import com.kycox.gqs.adapters.database.DatabaseSettings;
import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.QueueAddition;
import com.kycox.gqs.core.QueuedProject;
import com.kycox.gqs.core.QuotaExceededException;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.Requester;
import com.kycox.gqs.core.Username;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Le quota des utilisateurs (D80) : 3 demandes en attente et 10 ajoutées sur 24 heures. */
class PostgresMemberQuotaTest {

  private static final RepositoryUrl REPOSITORY = new RepositoryUrl("owner", "repo");
  private static final Instant START = Instant.parse("2027-01-01T10:00:00.250Z");

  @TempDir
  private Path folder;

  private DatabaseSettings settings;
  private Requester alice;

  @BeforeEach
  void createsTheAccount() {
    settings = TestDatabase.emptied().settings(folder);
    alice = new Requester.Member(register("alice", AccountRole.USER));
  }

  @Test
  void refusesAFourthWaitingRequest() {
    addWaiting(alice, 3);

    assertThatThrownBy(() -> add(queueAt(START), alice, "de-trop")).isInstanceOf(QuotaExceededException.class);
    assertThat(queueAt(START).findPage(1, 10, alice).total()).isEqualTo(3);
  }

  @Test
  void stillGivesTheNumberOfARequestThatWaitsAlready() {
    addWaiting(alice, 3);

    assertThat(add(queueAt(START), alice, "ref0")).isEqualTo(new QueueAddition(1, true));
  }

  @Test
  void countsARunningRequestAsWaiting() {
    addWaiting(alice, 3);
    PostgresProjectQueue queue = queueAt(START);
    queue.takeNext();

    assertThatThrownBy(() -> add(queue, alice, "de-trop")).isInstanceOf(QuotaExceededException.class);
  }

  @Test
  void freesAPlaceWhenARequestIsFinishedOrRemoved() {
    addWaiting(alice, 3);
    PostgresProjectQueue queue = queueAt(START);
    queue.recordFailure(1, "raison");
    assertThat(add(queue, alice, "apres-echec").alreadyWaiting()).isFalse();
    queue.remove(2, alice);

    assertThat(add(queue, alice, "apres-suppression").alreadyWaiting()).isFalse();
  }

  @Test
  void refusesAnEleventhRequestWithinADay() {
    addFinished(alice, 10);
    PostgresProjectQueue later = queueAt(START.plus(Duration.ofHours(23)));

    assertThatThrownBy(() -> add(later, alice, "de-trop")).isInstanceOf(QuotaExceededException.class);
  }

  @Test
  void forgetsTheAdditionsOfMoreThanADayAgo() {
    addFinished(alice, 10);
    PostgresProjectQueue nextDay = queueAt(START.plus(Duration.ofHours(24).plusSeconds(1)));

    assertThat(add(nextDay, alice, "le-lendemain").alreadyWaiting()).isFalse();
  }

  @Test
  void doesNotCountTheRequestsRemovedBeforeTheirAnalysis() {
    PostgresProjectQueue queue = queueAt(START);
    for (int i = 0; i < 12; i++) {
      queue.remove(add(queue, alice, "ref" + i).id(), alice);
    }

    assertThat(add(queue, alice, "encore").alreadyWaiting()).isFalse();
  }

  @Test
  void stillCountsARequestRemovedAfterTheWorkerTookIt() {
    PostgresProjectQueue queue = queueAt(START);
    for (int i = 0; i < 10; i++) {
      long id = add(queue, alice, "ref" + i).id();
      queue.takeNext();
      queue.release(id);
      queue.remove(id, alice);
    }

    assertThatThrownBy(() -> add(queue, alice, "de-trop")).isInstanceOf(QuotaExceededException.class);
    PostgresProjectQueue nextDay = queueAt(START.plus(Duration.ofHours(24).plusSeconds(1)));
    assertThat(add(nextDay, alice, "le-lendemain").alreadyWaiting()).isFalse();
  }

  @Test
  void limitsEachAccountOnItsOwn() {
    addWaiting(alice, 3);
    Requester bob = new Requester.Member(register("bob", AccountRole.USER));

    assertThat(add(queueAt(START), bob, "ref0").alreadyWaiting()).isFalse();
  }

  @Test
  void limitsNeitherTheAdministratorNorThisComputer() {
    Requester admin = new Requester.Administrator(register("chef", AccountRole.ADMIN));

    addWaiting(admin, 11);
    addWaiting(new Requester.ThisComputer(), 11);

    assertThat(queueAt(START).findPage(1, 10, admin).total()).isEqualTo(22);
  }

  @Test
  void neverExceedsTheQuotaWhenRequestsArriveTogether() throws Exception {
    PostgresProjectQueue queue = queueAt(START);
    List<Callable<Boolean>> requests = new ArrayList<>();
    for (int i = 0; i < 12; i++) {
      String ref = "ref" + i;
      requests.add(() -> isAccepted(queue, ref));
    }

    int accepted = 0;
    try (ExecutorService executor = Executors.newFixedThreadPool(requests.size())) {
      for (Future<Boolean> result : executor.invokeAll(requests)) {
        accepted += result.get() ? 1 : 0;
      }
    }

    assertThat(accepted).isEqualTo(3);
  }

  /** W4f : les demandes d'un compte désactivé attendent, sans être prises ni tenir une place de la file. */
  @Test
  void neitherTakesNorCountsTheRequestsOfADisabledAccount() {
    addWaiting(alice, 2);
    PostgresAccountAdministration accounts = new PostgresAccountAdministration(settings);
    long id = alice.account().orElseThrow();
    PostgresProjectQueue queue = new PostgresProjectQueue(settings, 1);

    accounts.disable(id);

    assertThat(queue.hasWaiting()).isFalse();
    assertThat(queue.takeNext()).isEmpty();
    assertThat(add(queue, new Requester.ThisComputer(), "autre").alreadyWaiting()).isFalse();
    assertThat(queue.findPage(1, 10, new Requester.ThisComputer()).total()).isEqualTo(3);

    accounts.enable(id);

    assertThat(queue.takeNext()).get().extracting(QueuedProject::id).isEqualTo(1L);
  }

  private boolean isAccepted(PostgresProjectQueue queue, String ref) {
    try {
      add(queue, alice, ref);
      return true;
    } catch (QuotaExceededException reached) {
      return false;
    }
  }

  private void addWaiting(Requester requester, int number) {
    PostgresProjectQueue queue = queueAt(START);
    for (int i = 0; i < number; i++) {
      add(queue, requester, "ref" + i);
    }
  }

  /** Des demandes ajoutées puis terminées : elles ne comptent plus que dans les ajouts de la journée. */
  private void addFinished(Requester requester, int number) {
    PostgresProjectQueue queue = queueAt(START);
    for (int i = 0; i < number; i++) {
      queue.recordFailure(add(queue, requester, "ref" + i).id(), "raison");
    }
  }

  private static QueueAddition add(PostgresProjectQueue queue, Requester requester, String ref) {
    return queue.add(REPOSITORY, new GitRef(ref), requester);
  }

  private PostgresProjectQueue queueAt(Instant now) {
    return new PostgresProjectQueue(settings, Clock.fixed(now, ZoneOffset.UTC));
  }

  private long register(String name, AccountRole role) {
    return new PostgresAccountRegistry(settings).register(new Username(name), "empreinte", role);
  }
}
