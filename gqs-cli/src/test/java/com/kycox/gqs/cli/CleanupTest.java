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

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CleanupTest {

  private final List<String> runs = new ArrayList<>();

  @Test
  void cleansUpOnceWhenClosed() {
    Cleanup cleanup = Cleanup.onExit(() -> runs.add("dossier"));

    cleanup.close();
    cleanup.close();
    Cleanup.runPending();

    assertThat(runs).containsExactly("dossier");
  }

  @Test
  void cleansUpTheLastOpenedFirstWhenTheProgramStops() {
    Cleanup directory = Cleanup.onExit(() -> runs.add("dossier"));
    Cleanup sandbox = Cleanup.onExit(() -> runs.add("bac à sable"));

    Cleanup.runPending();
    sandbox.close();
    directory.close();

    assertThat(runs).containsExactly("bac à sable", "dossier");
  }
}
