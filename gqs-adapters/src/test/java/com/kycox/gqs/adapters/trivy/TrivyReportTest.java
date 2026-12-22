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
package com.kycox.gqs.adapters.trivy;

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.core.LibraryFinding;
import java.util.List;
import org.junit.jupiter.api.Test;

class TrivyReportTest {

  @Test
  void readsOneFindingPerLine() {
    List<LibraryFinding> findings = TrivyReport.read("""
        CVE-2021-44228|org.apache.logging.log4j:log4j-core|CRITICAL
        CVE-2020-8203|lodash|HIGH
        GHSA-abcd-1234-wxyz|@scope/paquet|HIGH
        """);

    assertThat(findings).containsExactly(
        new LibraryFinding("CVE-2021-44228", "org.apache.logging.log4j:log4j-core", true),
        new LibraryFinding("CVE-2020-8203", "lodash", false),
        new LibraryFinding("GHSA-abcd-1234-wxyz", "@scope/paquet", false));
  }

  @Test
  void theSameFailureTwiceIsKeptOnce() {
    assertThat(TrivyReport.read("CVE-2020-8203|lodash|HIGH\nCVE-2020-8203|lodash|HIGH\n")).hasSize(1);
  }

  @Test
  void anEmptyOutputGivesNothing() {
    assertThat(TrivyReport.read("")).isEmpty();
  }

  @Test
  void dropsLinesThatAreNotAFinding() {
    assertThat(TrivyReport.read("""
        2026-12-22T07:04:51Z	FATAL	quelque chose a mal tourné
        CVE-2021-1|lodash|MEDIUM
        CVE-2021-1|lodash|LOW
        CVE-2021-1|lodash|high
        CVE-2021-1|lodash|HIGH|en trop
        CVE-2021-1||HIGH
        |lodash|HIGH
        """)).isEmpty();
  }

  @Test
  void aLibraryNameThatCouldFoolTheTerminalIsNotShown() {
    // Un nom choisi par le dépôt, avec une séquence d'échappement, un espace ou une barre verticale.
    assertThat(TrivyReport.read("CVE-2021-1000|a\u001b[31mb|HIGH\nCVE-2021-1000|a b|HIGH\nCVE-2021-1000|a|b|HIGH\n"))
        .isEmpty();
  }

  @Test
  void keepsOnlyTheFirstExamples() {
    StringBuilder output = new StringBuilder();
    for (int index = 1; index <= TrivyReport.MAXIMUM_EXAMPLES + 10; index++) {
      output.append("CVE-2021-").append(1000 + index).append("|lodash|HIGH\n");
    }

    assertThat(TrivyReport.read(output.toString())).hasSize(TrivyReport.MAXIMUM_EXAMPLES);
  }
}
