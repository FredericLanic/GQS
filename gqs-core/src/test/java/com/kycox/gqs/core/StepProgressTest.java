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

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class StepProgressTest {

  private static final Instant START = Instant.parse("2026-12-29T10:00:00Z");

  /** Ces noms sont écrits dans la file : en renommer un ferait ignorer les étapes déjà notées. */
  @Test
  void keepsTheNamesWrittenInTheQueue() {
    assertThat(AnalysisStep.values()).extracting(AnalysisStep::name).containsExactly("CLONE", "DEPENDENCIES", "BUILD",
        "SONAR", "SECRETS", "LIBRARIES", "CODE_SECURITY");
  }

  @Test
  void tellsApartAStepThatLastsAndAFinishedOne() {
    StepProgress lasting = new StepProgress(AnalysisStep.CLONE, START, Optional.empty());
    StepProgress finished = new StepProgress(AnalysisStep.CLONE, START, Optional.of(START.plusSeconds(3)));

    assertThat(lasting.finishedAt()).isEmpty();
    assertThat(finished.finishedAt()).contains(START.plusSeconds(3));
    assertThat(finished).isNotEqualTo(lasting);
  }
}
