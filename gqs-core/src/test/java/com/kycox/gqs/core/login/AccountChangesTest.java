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
import com.kycox.gqs.core.Username;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

/** Le changement de mot de passe par son titulaire, et le dépannage depuis ce poste. */
class AccountChangesTest {

  private static final Username ALICE = new Username("alice");

  private final List<String> written = new ArrayList<>();
  private final MemoryAttemptStore attempts = new MemoryAttemptStore();
  private final LoginThrottle throttle = new LoginThrottle(attempts, new MutableClock());

  @Test
  void keepsOnlyTheHashOfANewPassword() {
    ChangePassword change = new ChangePassword(password -> "empreinte", (id, version, hash) -> {
      written.add(id + " " + version + " " + hash);
      return OptionalLong.of(3);
    });

    try (Password password = password()) {
      assertThat(change.change(new AccountIdentity(7, ALICE, AccountRole.USER, 2), password)).hasValue(3);
    }
    assertThat(written).containsExactly("7 2 empreinte");
  }

  @Test
  void forgetsTheAttemptsOfAnAccountItResets() {
    throttle.countPassword(ALICE);

    assertThat(reset(true)).isTrue();

    assertThat(written).containsExactly("alice empreinte");
    assertThat(attempts.counters).isEmpty();
  }

  @Test
  void keepsTheCountersForAnUnknownName() {
    throttle.countPassword(ALICE);

    assertThat(reset(false)).isFalse();

    assertThat(attempts.counters).isNotEmpty();
  }

  private boolean reset(boolean known) {
    ResetAccount reset = new ResetAccount(password -> "empreinte", (username, hash) -> {
      written.add(username.value() + " " + hash);
      return known;
    }, throttle);
    try (Password password = password()) {
      return reset.reset(ALICE, password);
    }
  }

  private static Password password() {
    return new Password("un mot de passe long".toCharArray());
  }
}
