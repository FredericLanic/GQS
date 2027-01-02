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
import com.kycox.gqs.core.totp.SecondFactor;
import com.kycox.gqs.core.totp.TotpEnrolment;
import com.kycox.gqs.core.totp.TotpRegistry;
import com.kycox.gqs.core.totp.TotpRenewal;
import java.lang.reflect.Proxy;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ReauthenticationTest {

  private static final String RIGHT = "un mot de passe juste";
  private static final String CODE = "ABCD-EFGH-2345-67AB";
  private static final AccountIdentity ALICE = new AccountIdentity(7, new Username("alice"), AccountRole.USER, 1);

  private final MutableClock clock = new MutableClock();
  private boolean rightCode = true;
  private final PasswordHasher hasher = password -> "#" + new String(password.characters());
  /** Seul le code de secours est consulté. */
  private final TotpRegistry registry = (TotpRegistry) Proxy.newProxyInstance(TotpRegistry.class.getClassLoader(),
      new Class<?>[] {TotpRegistry.class}, (proxy, method, arguments) -> method.getName().equals("useRecoveryCode") && rightCode);
  private long storedId = ALICE.id();
  private long storedVersion = ALICE.sessionVersion();

  private final Reauthentication reauthentication = reauthentication();

  @Test
  void acceptsTheRightPasswordThenTheRightCode() {
    assertThat(confirm(RIGHT)).isEqualTo(new LoginAnswer.Accepted<>(ALICE));
  }

  @Test
  void refusesAWrongPasswordWhateverTheCode() {
    assertThat(confirm("un mot de passe faux")).isEqualTo(new LoginAnswer.Refused<>());
  }

  /** Le nom libéré puis repris ne donne pas la main sur la session de l'ancien compte. */
  @Test
  void refusesAnotherAccountOfTheSameName() {
    storedId = 8;

    assertThat(confirm(RIGHT)).isEqualTo(new LoginAnswer.Refused<>());
  }

  @Test
  void refusesAWrongCodeAfterTheRightPassword() {
    rightCode = false;

    assertThat(confirm(RIGHT)).isEqualTo(new LoginAnswer.Refused<>());
  }

  @Test
  void refusesASessionOpenedBeforeTheAccountChanged() {
    storedVersion = 2;

    assertThat(confirm(RIGHT)).isEqualTo(new LoginAnswer.Refused<>());
  }

  @Test
  void makesTheHolderWaitAfterTooManyAttempts() {
    for (int attempt = 0; attempt < 6; attempt++) {
      confirm("un mot de passe faux");
    }

    assertThat(confirm(RIGHT)).isInstanceOf(LoginAnswer.Delayed.class);
  }

  private LoginAnswer<AccountIdentity> confirm(String password) {
    return reauthentication.confirm(ALICE, password.toCharArray(), CODE);
  }

  private Reauthentication reauthentication() {
    LoginThrottle throttle = new LoginThrottle(new MemoryAttemptStore(), clock);
    PasswordLogin passwords = new PasswordLogin(throttle,
        username -> Optional.of(new StoredAccount(storedId, username, "#" + RIGHT, AccountRole.USER, false, storedVersion)),
        hasher,
        (Password password, String hash) -> hash.equals(hasher.hash(password)));
    return new Reauthentication(passwords, new SecondFactorLogin(throttle, new SecondFactor(registry, clock),
        new TotpEnrolment(registry, clock), new TotpRenewal(registry, clock)));
  }
}
