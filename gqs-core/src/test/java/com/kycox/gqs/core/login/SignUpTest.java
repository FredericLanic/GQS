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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.core.AccountRegistry;
import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.Password;
import com.kycox.gqs.core.PasswordHasher;
import com.kycox.gqs.core.Username;
import com.kycox.gqs.core.UsernameTakenException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SignUpTest {

  private static final Username ALICE = new Username("alice");

  private final List<String> registered = new ArrayList<>();
  private final Set<Username> taken = new HashSet<>();
  private final List<String> hashed = new ArrayList<>();
  private final PasswordHasher hasher = password -> {
    hashed.add("hash");
    return "hash";
  };
  private final AccountRegistry accounts = (username, hash, role) -> {
    if (!taken.add(username)) {
      throw new UsernameTakenException(username);
    }
    registered.add(username.value() + " " + role);
    return 7;
  };
  private final MutableClock clock = new MutableClock();
  private final List<Instant> releasedBefore = new ArrayList<>();
  private final SignUp signUp = new SignUp(new LoginThrottle(new MemoryAttemptStore(), clock), hasher, accounts,
      releasedBefore::add, clock);

  @Test
  void createsAUserAndNeverAnAdministrator() {
    SignUp.Outcome outcome = register(ALICE);

    assertThat(outcome).isEqualTo(new SignUp.Outcome.Created(new AccountIdentity(7, ALICE, AccountRole.USER, 1)));
    assertThat(registered).containsExactly("alice USER");
  }

  @Test
  void releasesTheNamesNeverActivatedForADayBeforeCreating() {
    register(ALICE);

    assertThat(releasedBefore).containsExactly(clock.instant().minus(Duration.ofHours(24)));
  }

  @Test
  void saysThatTheNameIsTaken() {
    register(ALICE);

    assertThatThrownBy(() -> register(ALICE)).isInstanceOf(UsernameTakenException.class);
  }

  @Test
  void delaysTooManySignUpsBeforeHashingAnything() {
    for (int signUp = 0; signUp < 6; signUp++) {
      register(new Username("user" + signUp));
    }

    SignUp.Outcome outcome = register(ALICE);

    assertThat(outcome).isInstanceOf(SignUp.Outcome.Delayed.class);
    assertThat(hashed).hasSize(6);
    assertThat(registered).hasSize(6);
    assertThat(releasedBefore).hasSize(6);
  }

  private SignUp.Outcome register(Username username) {
    try (Password password = new Password("un mot de passe long".toCharArray())) {
      return signUp.register(username, password);
    }
  }
}
