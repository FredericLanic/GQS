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
package com.kycox.gqs.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BuildStepTest {

  private static final Duration ONE_MINUTE = Duration.ofMinutes(1);

  @Test
  void keepsItsOwnCopyOfTheCommand() {
    List<String> command = new ArrayList<>(List.of("mvn", "verify"));

    BuildStep step = new BuildStep(command, NetworkAccess.NONE, ONE_MINUTE);
    command.add("-X");

    assertThat(step.command()).containsExactly("mvn", "verify");
  }

  @Test
  void refusesAnEmptyCommand() {
    List<String> nothing = List.of();

    assertThatThrownBy(() -> new BuildStep(nothing, NetworkAccess.NONE, ONE_MINUTE))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void refusesAStepWithoutTimeToRun() {
    List<String> command = List.of("mvn");

    assertThatThrownBy(() -> new BuildStep(command, NetworkAccess.DEPENDENCIES_ONLY, Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
