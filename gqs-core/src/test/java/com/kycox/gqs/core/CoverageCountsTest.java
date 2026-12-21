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

import org.junit.jupiter.api.Test;

class CoverageCountsTest {

  @Test
  void dividesTheCoveredByWhatMustBeCovered() {
    assertThat(new CoverageCounts(200, 50).percent()).hasValue(75.0);
  }

  @Test
  void nothingToCoverIsNotAPercentage() {
    assertThat(new CoverageCounts(0, 0).percent()).isEmpty();
  }

  @Test
  void addsCountsInsteadOfAveragingPercentages() {
    CoverageCounts small = new CoverageCounts(10, 10);
    CoverageCounts big = new CoverageCounts(990, 0);

    assertThat(small.plus(big)).isEqualTo(new CoverageCounts(1000, 10));
    assertThat(small.plus(big).percent()).hasValue(99.0);
  }

  @Test
  void refusesImpossibleCounts() {
    assertThatThrownBy(() -> new CoverageCounts(-1, 0)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new CoverageCounts(5, -1)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new CoverageCounts(5, 6)).isInstanceOf(IllegalArgumentException.class);
  }
}
