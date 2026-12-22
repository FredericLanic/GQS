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

class SecretCheckTest {

  private static SecretFinding finding(int line) {
    return new SecretFinding("aws-access-token", "src/conf.properties", line);
  }

  @Test
  void noSecretPasses() {
    CheckResult result = SecretCheck.evaluate(SecretFindings.none(12));

    assertThat(result.status()).isEqualTo(CheckStatus.PASSED);
    assertThat(result.scope()).isEqualTo(CheckResult.GLOBAL);
    assertThat(result.name()).isEqualTo("secrets");
    assertThat(result.detail()).isEqualTo("12 fichiers copiés pour la recherche");
  }

  @Test
  void oneFileIsInTheSingular() {
    assertThat(SecretCheck.evaluate(SecretFindings.none(1)).detail()).isEqualTo("1 fichier copié pour la recherche");
  }

  @Test
  void anEmptyCopyProvesNothingSoItIsNotEvaluated() {
    CheckResult result = SecretCheck.evaluate(SecretFindings.none(0));

    assertThat(result.status()).isEqualTo(CheckStatus.NOT_EVALUATED);
    assertThat(result.detail()).isEqualTo("aucun fichier copié pour la recherche");
  }

  @Test
  void aSecretRejectsTheRepositoryAndSaysWhereWithoutShowingIt() {
    CheckResult result = SecretCheck.evaluate(SecretFindings.found(List.of(finding(3)), 12));

    assertThat(result.status()).isEqualTo(CheckStatus.FAILED);
    assertThat(result.detail()).isEqualTo("secrets trouvés : aws-access-token src/conf.properties:3");
  }

  @Test
  void aSecretWithoutReadableExampleStillRejects() {
    CheckResult result = SecretCheck.evaluate(SecretFindings.found(List.of(), 12));

    assertThat(result.status()).isEqualTo(CheckStatus.FAILED);
    assertThat(result.detail()).isEqualTo("au moins un secret trouvé");
  }

  @Test
  void onlyTheFirstExamplesAreShown() {
    List<SecretFinding> many = new ArrayList<>();
    for (int line = 1; line <= 8; line++) {
      many.add(finding(line));
    }

    CheckResult result = SecretCheck.evaluate(SecretFindings.found(many, 12));

    assertThat(result.detail()).contains("src/conf.properties:5").doesNotContain("src/conf.properties:6")
        .endsWith("; et au moins 3 de plus");
  }

  @Test
  void aSearchThatFailedIsNotEvaluated() {
    CheckResult result = SecretCheck.notEvaluated("Gitleaks a échoué");

    assertThat(result.status()).isEqualTo(CheckStatus.NOT_EVALUATED);
    assertThat(result.detail()).isEqualTo("Gitleaks a échoué");
  }

  @Test
  void examplesWithoutSecretAreRefused() {
    assertThatThrownBy(() -> new SecretFindings(false, List.of(finding(1)), 1))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aNegativeCountIsRefused() {
    assertThatThrownBy(() -> SecretFindings.none(-1)).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aFindingNeedsARealLine() {
    assertThatThrownBy(() -> new SecretFinding("r", "f", 0)).isInstanceOf(IllegalArgumentException.class);
  }
}
