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
package com.kycox.gqs.adapters.program;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class RunnerTest {

  private final Runner current = Runner.current();

  @Test
  void knowsThatThisProgramIsRunning() {
    assertThat(current.isAlive()).isTrue();
    assertThat(current.isGone()).isFalse();
  }

  @Test
  void acceptsAStartTimeThatVariesALittle() {
    Runner sameProgram = new Runner(current.pid(), current.startedAt().plusSeconds(1));

    assertThat(sameProgram.isAlive()).isTrue();
    assertThat(sameProgram.isGone()).isFalse();
  }

  @Test
  void knowsThatAnotherProgramTookItsNumber() {
    Runner former = new Runner(current.pid(), current.startedAt().minusSeconds(3600));

    assertThat(former.isAlive()).isFalse();
    assertThat(former.isGone()).isTrue();
  }

  @Test
  void saysNothingForSureWithoutAStartTime() {
    Runner unknown = new Runner(current.pid(), Instant.EPOCH);

    assertThat(unknown.isAlive()).isFalse();
    assertThat(unknown.isGone()).isFalse();
  }

  @Test
  void knowsThatAFinishedProgramIsGone() throws Exception {
    Process process = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-version")
        .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
    Runner finished = new Runner(process.pid(), process.info().startInstant().orElse(Instant.now()));
    process.waitFor();

    assertThat(finished.isAlive()).isFalse();
    assertThat(finished.isGone()).isTrue();
  }

  @Test
  void recognisesOnlyTheProgramThatAsks() {
    ProcessHandle parent = ProcessHandle.current().parent().orElseThrow();

    assertThat(current.isCurrent()).isTrue();
    assertThat(new Runner(parent.pid(), parent.info().startInstant().orElseThrow()).isCurrent()).isFalse();
    assertThat(new Runner(current.pid(), current.startedAt().minusSeconds(3600)).isCurrent()).isFalse();
    assertThat(new Runner(current.pid(), Instant.EPOCH).isCurrent()).isFalse();
  }
}
