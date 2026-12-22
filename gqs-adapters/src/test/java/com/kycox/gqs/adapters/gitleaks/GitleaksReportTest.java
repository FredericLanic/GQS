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
package com.kycox.gqs.adapters.gitleaks;

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.core.SecretFinding;
import java.util.List;
import org.junit.jupiter.api.Test;

class GitleaksReportTest {

  @Test
  void readsOneFindingPerLineAndDropsTheSourcesFolder() {
    List<SecretFinding> findings = GitleaksReport.read(
        "generic-api-key|/scan/src/conf.properties|2\naws-access-token|/scan/src/app/Main.java|17\n");

    assertThat(findings).containsExactly(new SecretFinding("generic-api-key", "conf.properties", 2),
        new SecretFinding("aws-access-token", "app/Main.java", 17));
  }

  @Test
  void anEmptyOutputGivesNothing() {
    assertThat(GitleaksReport.read("")).isEmpty();
  }

  @Test
  void dropsLinesThatAreNotAFinding() {
    assertThat(GitleaksReport.read("""
        11:28PM FTL quelque chose a mal tourné
        bonne-regle|/etc/passwd|1
        bonne-regle|/scan/src/../../etc/passwd|1
        bonne-regle|/scan/src/ok.txt|0
        bonne-regle|/scan/src/ok.txt|abc
        Règle|/scan/src/ok.txt|3
        bonne-regle|/scan/src/ok.txt|3|en trop
        """)).isEmpty();
  }

  @Test
  void aFileNameThatCouldFoolTheTerminalIsNotShown() {
    // Un nom de fichier choisi par le dépôt, avec une séquence d'échappement ou une barre verticale.
    assertThat(GitleaksReport.read("regle|/scan/src/a\u001b[31mb.txt|4\nregle|/scan/src/a|b.txt|4\n")).isEmpty();
  }

  @Test
  void keepsAccentsAndSpacesInFileNames() {
    assertThat(GitleaksReport.read("regle|/scan/src/mon dossier/clé.txt|5"))
        .containsExactly(new SecretFinding("regle", "mon dossier/clé.txt", 5));
  }

  @Test
  void keepsOnlyTheFirstExamples() {
    StringBuilder output = new StringBuilder();
    for (int line = 1; line <= GitleaksReport.MAXIMUM_EXAMPLES + 10; line++) {
      output.append("regle|/scan/src/a.txt|").append(line).append('\n');
    }

    assertThat(GitleaksReport.read(output.toString())).hasSize(GitleaksReport.MAXIMUM_EXAMPLES);
  }
}
