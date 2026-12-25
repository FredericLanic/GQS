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

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CodeSecurityCheckTest {

  private static CodeFinding finding(int number, boolean high) {
    return new CodeFinding("SQL_INJECTION_JDBC", "com.example.Dao:" + number, high);
  }

  @Test
  void noProblemPasses() {
    CheckResult result = CodeSecurityCheck.evaluate(CodeFindings.none(12));

    assertThat(result.status()).isEqualTo(CheckStatus.PASSED);
    assertThat(result.scope()).isEqualTo("java");
    assertThat(result.name()).isEqualTo("security");
    assertThat(result.detail()).isEqualTo("12 classes lues pour la recherche");
  }

  @Test
  void oneClassIsInTheSingular() {
    assertThat(CodeSecurityCheck.evaluate(CodeFindings.none(1)).detail()).isEqualTo("1 classe lue pour la recherche");
  }

  @Test
  void noClassReadProvesNothingSoItIsNotEvaluated() {
    CheckResult result = CodeSecurityCheck.evaluate(CodeFindings.none(0));

    assertThat(result.status()).isEqualTo(CheckStatus.NOT_EVALUATED);
    assertThat(result.detail()).isEqualTo("aucune classe lue pour la recherche");
  }

  @Test
  void aHighProblemRejectsAndTheMediumOnesAreCountedToo() {
    CheckResult result = CodeSecurityCheck.evaluate(
        CodeFindings.found(1, 1, List.of(finding(1, true), finding(2, false)), 12));

    assertThat(result.status()).isEqualTo(CheckStatus.FAILED);
    assertThat(result.detail()).isEqualTo("1 problème de sécurité de priorité haute : SQL_INJECTION_JDBC "
        + "com.example.Dao:1 ; 1 de priorité moyenne à relire");
  }

  @Test
  void onlyMediumProblemsAreWarningsThatDoNotReject() {
    CheckResult result = CodeSecurityCheck.evaluate(
        CodeFindings.found(0, 2, List.of(finding(1, false), finding(2, false)), 12));

    assertThat(result.status()).isEqualTo(CheckStatus.WARNING);
    assertThat(result.detail()).isEqualTo("2 problèmes de sécurité de priorité moyenne à relire : "
        + "SQL_INJECTION_JDBC com.example.Dao:1 ; SQL_INJECTION_JDBC com.example.Dao:2");
  }

  @Test
  void oneMediumProblemIsInTheSingular() {
    CheckResult result = CodeSecurityCheck.evaluate(CodeFindings.found(0, 1, List.of(finding(1, false)), 12));

    assertThat(result.detail()).startsWith("1 problème de sécurité de priorité moyenne à relire : ");
  }

  @Test
  void aProblemWithoutReadableExampleStillRejectsOrWarns() {
    CheckResult rejected = CodeSecurityCheck.evaluate(CodeFindings.found(1, 0, List.of(), 12));
    CheckResult warned = CodeSecurityCheck.evaluate(CodeFindings.found(0, 3, List.of(), 12));

    assertThat(rejected.status()).isEqualTo(CheckStatus.FAILED);
    assertThat(rejected.detail()).isEqualTo("1 problème de sécurité de priorité haute");
    assertThat(warned.status()).isEqualTo(CheckStatus.WARNING);
    assertThat(warned.detail()).isEqualTo("3 problèmes de sécurité de priorité moyenne à relire");
  }

  @Test
  void onlyTheFirstExamplesAreShownAndTheRestIsCountedFromTheTotal() {
    List<CodeFinding> many = new ArrayList<>();
    for (int number = 1; number <= CodeSecurityCheck.SHOWN_EXAMPLES + 3; number++) {
      many.add(finding(number, false));
    }

    CheckResult result = CodeSecurityCheck.evaluate(CodeFindings.found(0, 60, many, 12));

    assertThat(result.detail()).contains("Dao:50").doesNotContain("Dao:51").endsWith("et 10 de plus");
  }

  @Test
  void aDozenWarningsAreAllListedToBeReviewed() {
    List<CodeFinding> twelve = new ArrayList<>();
    for (int number = 1; number <= 12; number++) {
      twelve.add(finding(number, false));
    }

    CheckResult result = CodeSecurityCheck.evaluate(CodeFindings.found(0, 12, twelve, 30));

    assertThat(result.detail()).startsWith("12 problèmes de sécurité de priorité moyenne à relire : ")
        .contains("Dao:1 ;", "Dao:12").doesNotContain("de plus");
  }

  @Test
  void aWarningDoesNotHideAnotherPriorityInTheExamples() {
    CheckResult result = CodeSecurityCheck.evaluate(
        CodeFindings.found(1, 1, List.of(finding(1, false), finding(2, true)), 12));

    assertThat(result.detail()).contains("Dao:2").doesNotContain("Dao:1");
  }

  @Test
  void aSearchThatCouldNotHappenIsNotEvaluated() {
    CheckResult result = CodeSecurityCheck.notEvaluated("recherche impossible : Docker absent");

    assertThat(result.status()).isEqualTo(CheckStatus.NOT_EVALUATED);
    assertThat(result.scope()).isEqualTo("java");
    assertThat(result.detail()).isEqualTo("recherche impossible : Docker absent");
  }

  @Test
  void findingsAreConsistent() {
    assertThatThrownBy(() -> new CodeFindings(0, 0, List.of(finding(1, true)), 1))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new CodeFindings(-1, 0, List.of(), 1)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> CodeFindings.none(-1)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new CodeFinding(null, "a:1", true)).isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new CodeFinding("T", null, true)).isInstanceOf(NullPointerException.class);
  }
}
