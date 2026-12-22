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

class LibraryCheckTest {

  private static LibraryFinding finding(int number, boolean critical) {
    return new LibraryFinding("CVE-2021-" + number, "org.example:lib", critical);
  }

  @Test
  void noFailurePasses() {
    CheckResult result = LibraryCheck.evaluate(LibraryFindings.none(12));

    assertThat(result.status()).isEqualTo(CheckStatus.PASSED);
    assertThat(result.scope()).isEqualTo(CheckResult.GLOBAL);
    assertThat(result.name()).isEqualTo("libraries");
    assertThat(result.detail()).isEqualTo("12 fichiers copiés pour la recherche");
  }

  @Test
  void oneFileIsInTheSingular() {
    assertThat(LibraryCheck.evaluate(LibraryFindings.none(1)).detail()).isEqualTo("1 fichier copié pour la recherche");
  }

  @Test
  void anEmptyCopyProvesNothingSoItIsNotEvaluated() {
    CheckResult result = LibraryCheck.evaluate(LibraryFindings.none(0));

    assertThat(result.status()).isEqualTo(CheckStatus.NOT_EVALUATED);
    assertThat(result.detail()).isEqualTo("aucun fichier copié pour la recherche");
  }

  @Test
  void aHighOrCriticalFailureRejects() {
    CheckResult result = LibraryCheck.evaluate(
        LibraryFindings.found(List.of(finding(1, true), finding(2, false)), 12));

    assertThat(result.status()).isEqualTo(CheckStatus.FAILED);
    assertThat(result.detail()).isEqualTo("bibliothèques vulnérables : CVE-2021-1 org.example:lib (critique)"
        + " ; CVE-2021-2 org.example:lib (haute)");
  }

  @Test
  void aFailureWithoutReadableExampleStillRejects() {
    CheckResult result = LibraryCheck.evaluate(LibraryFindings.found(List.of(), 12));

    assertThat(result.status()).isEqualTo(CheckStatus.FAILED);
    assertThat(result.detail()).isEqualTo("au moins une faille haute ou critique trouvée");
  }

  @Test
  void onlyTheFirstExamplesAreShownAndTheRestIsCounted() {
    List<LibraryFinding> many = new ArrayList<>();
    for (int number = 1; number <= LibraryCheck.SHOWN_EXAMPLES + 3; number++) {
      many.add(finding(number, false));
    }

    CheckResult result = LibraryCheck.evaluate(LibraryFindings.found(many, 12));

    assertThat(result.detail()).contains("CVE-2021-5").doesNotContain("CVE-2021-6").endsWith("et au moins 3 de plus");
  }

  @Test
  void aSearchThatCouldNotHappenIsNotEvaluated() {
    CheckResult result = LibraryCheck.notEvaluated("recherche impossible : Docker absent");

    assertThat(result.status()).isEqualTo(CheckStatus.NOT_EVALUATED);
    assertThat(result.detail()).isEqualTo("recherche impossible : Docker absent");
  }

  @Test
  void findingsAreConsistent() {
    assertThatThrownBy(() -> new LibraryFindings(false, List.of(finding(1, true)), 1))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> LibraryFindings.none(-1)).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new LibraryFinding(null, "lib", true)).isInstanceOf(NullPointerException.class);
    assertThatThrownBy(() -> new LibraryFinding("CVE-2021-1", null, true)).isInstanceOf(NullPointerException.class);
  }
}
