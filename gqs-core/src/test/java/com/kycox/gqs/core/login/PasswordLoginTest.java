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
package com.kycox.gqs.core.login;

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.Password;
import com.kycox.gqs.core.PasswordHasher;
import com.kycox.gqs.core.Username;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PasswordLoginTest {

  private static final String RIGHT = "un mot de passe juste";
  private static final StoredAccount ALICE =
      new StoredAccount(7, new Username("alice"), "#" + RIGHT, AccountRole.ADMIN, false, 1);

  private final MutableClock clock = new MutableClock();
  private final MemoryAttemptStore store = new MemoryAttemptStore();
  private final List<String> checkedHashes = new ArrayList<>();

  /** Une empreinte de test : le mot de passe précédé d'un dièse. */
  private final PasswordHasher hasher = password -> "#" + new String(password.characters());

  private final PasswordLogin login = new PasswordLogin(new LoginThrottle(store, clock),
      username -> Optional.of(ALICE).filter(account -> account.username().equals(username)), hasher, this::matches);

  @Test
  void acceptsTheRightPasswordOfAKnownNameWhateverItsCase() {
    assertThat(attempt("Alice", RIGHT)).isEqualTo(new LoginAnswer.Accepted<>(ALICE.identity()));
  }

  @Test
  void refusesAWrongPassword() {
    assertThat(attempt("alice", "un mot de passe faux")).isEqualTo(new LoginAnswer.Refused<>());
  }

  @Test
  void doesTheSameWorkForAnUnknownOrImpossibleNameOrPassword() {
    assertThat(attempt("mallory", RIGHT)).isEqualTo(new LoginAnswer.Refused<>());
    assertThat(attempt("pas un nom !", RIGHT)).isEqualTo(new LoginAnswer.Refused<>());
    assertThat(attempt("alice", "court")).isEqualTo(new LoginAnswer.Refused<>());

    assertThat(checkedHashes).hasSize(3);
  }

  @Test
  void neverAcceptsTheStandInPassword() {
    assertThat(attempt("mallory", "aucun-compte-ici")).isEqualTo(new LoginAnswer.Refused<>());
  }

  @Test
  void checksNothingOnceThereAreTooManyAttemptsOnOneName() {
    for (int attempt = 0; attempt < 6; attempt++) {
      attempt("alice", "un mot de passe faux");
    }
    checkedHashes.clear();

    assertThat(attempt("alice", RIGHT)).isInstanceOf(LoginAnswer.Delayed.class);
    assertThat(checkedHashes).isEmpty();
  }

  @Test
  void checksNothingOnceThereAreTooManyAttemptsAltogether() {
    for (int attempt = 0; attempt < 31; attempt++) {
      attempt("nom" + attempt, RIGHT);
    }

    assertThat(attempt("alice", RIGHT)).isInstanceOf(LoginAnswer.Delayed.class);
    assertThat(store.counters).doesNotContainKey(LoginThrottle.key("password:", ALICE.username()));
  }

  @Test
  void refusesADisabledAccountAfterTheSameWorkAsAWrongPassword() {
    StoredAccount disabled =
        new StoredAccount(7, ALICE.username(), ALICE.passwordHash(), AccountRole.ADMIN, true, 1);
    PasswordLogin closed = new PasswordLogin(new LoginThrottle(store, clock), username -> Optional.of(disabled),
        hasher, this::matches);

    assertThat(closed.attempt("alice", RIGHT.toCharArray())).isEqualTo(new LoginAnswer.Refused<>());
    assertThat(checkedHashes).containsExactly(ALICE.passwordHash());
  }

  @Test
  void neverShowsTheHash() {
    assertThat(ALICE.toString()).doesNotContain(RIGHT).contains("alice");
  }

  private boolean matches(Password password, String hash) {
    checkedHashes.add(hash);
    return hash.equals(hasher.hash(password));
  }

  private LoginAnswer<AccountIdentity> attempt(String name, String password) {
    return login.attempt(name, password.toCharArray());
  }
}
