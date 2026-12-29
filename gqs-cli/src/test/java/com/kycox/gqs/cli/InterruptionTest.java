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
package com.kycox.gqs.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class InterruptionTest {

  private final AtomicInteger notices = new AtomicInteger();

  @Test
  void seesNothingWhileTheProgramRuns() {
    try (Interruption interruption = Interruption.watch(notices::incrementAndGet)) {
      assertThat(interruption.happened()).isFalse();
    }
    assertThat(notices).hasValue(0);
  }

  @Test
  void tellsTheUserWhenTheProgramStops() {
    try (Interruption interruption = Interruption.watch(notices::incrementAndGet)) {
      interruption.hook().run();

      assertThat(interruption.happened()).isTrue();
      assertThat(notices).hasValue(1);
    }
  }

  @Test
  void waitsNoLongerThanAskedAndStopsWaitingWhenTheProgramStops() {
    try (Interruption interruption = Interruption.watch(notices::incrementAndGet)) {
      assertThat(interruption.happensWithin(Duration.ofMillis(1))).isFalse();

      interruption.hook().run();

      assertThat(interruption.happensWithin(Duration.ofDays(1))).isTrue();
    }
  }

  @Test
  void stopsWatchingOnceClosed() {
    Interruption interruption = Interruption.watch(notices::incrementAndGet);

    interruption.close();

    assertThat(Runtime.getRuntime().removeShutdownHook(interruption.hook())).isFalse();
  }

  @Test
  void treatsAnInterruptedThreadAsAStop() {
    try (Interruption interruption = Interruption.watch(notices::incrementAndGet)) {
      Thread.currentThread().interrupt();

      assertThat(interruption.happened()).isTrue();
      assertThat(Thread.interrupted()).isTrue();
    }
  }
}
