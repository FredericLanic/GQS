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
package com.kycox.gqs.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WorkerCommandTest {

  @Test
  void givesThePowerShellCommandOnWindows() {
    assertThat(WorkerCommand.forSystem("Windows 11"))
        .isEqualTo("& \"$env:JAVA_HOME\\bin\\java.exe\" -jar gqs-cli\\target\\gqs.jar process --watch");
  }

  @ParameterizedTest
  @ValueSource(strings = {"Linux", "Mac OS X"})
  void givesTheShellCommandElsewhere(String system) {
    assertThat(WorkerCommand.forSystem(system))
        .isEqualTo("\"$JAVA_HOME/bin/java\" -jar gqs-cli/target/gqs.jar process --watch");
  }
}
