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

import com.kycox.gqs.core.Username;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class LoginThrottleTest {

  private static final Username ALICE = new Username("alice");
  private static final Username BOB = new Username("bob");

  private final MutableClock clock = new MutableClock();
  private final MemoryAttemptStore store = new MemoryAttemptStore();
  private final LoginThrottle throttle = new LoginThrottle(store, clock);

  @Test
  void letsTheFirstAttemptsThroughThenDoublesTheWait() {
    attempts(ALICE, 6);

    assertThat(throttle.countPassword(ALICE)).contains(in(Duration.ofSeconds(1)));
    clock.advance(Duration.ofSeconds(1));
    assertThat(throttle.countPassword(ALICE)).isEmpty();
    assertThat(throttle.countPassword(ALICE)).contains(in(Duration.ofSeconds(2)));
    assertThat(throttle.countPassword(BOB)).isEmpty();
  }

  @Test
  void neverWaitsLongerThanTheMaximumHoweverManyAttempts() {
    for (int attempt = 0; attempt < 80; attempt++) {
      assertThat(throttle.countPassword(ALICE)).isEmpty();
      clock.advance(Duration.ofMinutes(15));
    }
    assertThat(throttle.countPassword(ALICE)).isEmpty();
    assertThat(throttle.countPassword(ALICE)).contains(in(Duration.ofMinutes(15)));
  }

  @Test
  void startsAgainAfterAQuietDay() {
    attempts(ALICE, 6);
    clock.advance(Duration.ofDays(1));

    attempts(ALICE, 6);
  }

  @Test
  void forgetsAnAccountThatProvedWhoItIs() {
    attempts(ALICE, 6);

    throttle.forget(ALICE);

    assertThat(throttle.countPassword(ALICE)).isEmpty();
  }

  @Test
  void countsTheCodesApartFromThePasswords() {
    attempts(ALICE, 6);

    assertThat(throttle.countSecondFactor(ALICE)).isEmpty();
  }

  @Test
  void neverWritesATypedNameInClear() {
    throttle.countPassword(ALICE);
    throttle.countSecondFactor(ALICE);

    assertThat(store.counters).hasSize(2).allSatisfy((key, attempts) -> assertThat(key).doesNotContain("alice"));
  }

  @Test
  void forgetsEveryCounterOnDemand() {
    throttle.countOverall();
    throttle.countPassword(ALICE);
    throttle.countSecondFactor(BOB);

    throttle.forgetAll();

    assertThat(store.counters).isEmpty();
  }

  @Test
  void limitsAllAttemptsTogetherForAShortTimeAtMost() {
    for (int attempt = 0; attempt < 31; attempt++) {
      assertThat(throttle.countOverall()).isEmpty();
    }
    assertThat(throttle.countOverall()).contains(in(Duration.ofSeconds(1)));
    for (int attempt = 0; attempt < 20; attempt++) {
      clock.advance(Duration.ofMinutes(1));
      assertThat(throttle.countOverall()).isEmpty();
    }
    assertThat(throttle.countOverall()).contains(in(Duration.ofMinutes(1)));
  }

  @Test
  void dropsTheCountersNobodyNeedsAnyMore() {
    throttle.countPassword(ALICE);
    clock.advance(Duration.ofDays(2));

    throttle.countOverall();

    assertThat(store.counters).containsOnlyKeys("*");
  }

  @Test
  void countsTheSignUpsApartAndNeverWaitsMoreThanAnHour() {
    for (int signUp = 0; signUp < 6; signUp++) {
      assertThat(throttle.countSignUp()).isEmpty();
    }
    assertThat(throttle.countSignUp()).contains(in(Duration.ofSeconds(1)));
    assertThat(throttle.countOverall()).isEmpty();
    assertThat(throttle.countPassword(ALICE)).isEmpty();
    for (int signUp = 0; signUp < 20; signUp++) {
      clock.advance(Duration.ofHours(1));
      assertThat(throttle.countSignUp()).isEmpty();
    }
    assertThat(throttle.countSignUp()).contains(in(Duration.ofHours(1)));
  }

  /** Autant d'essais admis de suite. */
  private void attempts(Username username, int count) {
    for (int attempt = 0; attempt < count; attempt++) {
      assertThat(throttle.countPassword(username)).isEmpty();
    }
  }

  private Instant in(Duration delay) {
    return clock.instant().plus(delay);
  }
}
