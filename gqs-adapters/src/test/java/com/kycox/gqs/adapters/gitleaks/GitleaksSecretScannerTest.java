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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.adapters.docker.DockerCli;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.SecretFinding;
import com.kycox.gqs.core.SecretFindings;
import com.kycox.gqs.core.StepResult;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Le sens du code de sortie de Gitleaks : 0 aucun secret, 2 au moins un, le reste est une panne. */
class GitleaksSecretScannerTest {

  private StepResult gitleaks = new StepResult(0, false, "");
  private String preparation = "12\n";
  private final List<String> commands = new ArrayList<>();

  private GitleaksSecretScanner scanner() {
    DockerCli docker = (arguments, environment, timeout) -> {
      commands.add(String.join(" ", arguments));
      if (arguments.getFirst().equals("start")) {
        return new StepResult(0, false, preparation);
      }
      return arguments.getFirst().equals("run") ? gitleaks : new StepResult(0, false, "");
    };
    return new GitleaksSecretScanner(
        new GitleaksContainer(docker, GitleaksSettings.defaults(), ResourceLimits.DEFAULTS, warning -> { }));
  }

  @Test
  void exitCodeZeroMeansNoSecret() {
    assertThat(scanner().scan(Path.of("clone"))).isEqualTo(SecretFindings.none(12));
  }

  @Test
  void exitCodeTwoMeansASecretWhateverTheOutputSays() {
    gitleaks = new StepResult(2, false, "n'importe quoi");

    SecretFindings findings = scanner().scan(Path.of("clone"));

    assertThat(findings.found()).isTrue();
    assertThat(findings.examples()).isEmpty();
    assertThat(findings.filesCopied()).isEqualTo(12);
  }

  @Test
  void anUnreadableCountMeansThePreparationDidNotDoWhatWeThink() {
    preparation = "plus de place\n";

    assertThatThrownBy(() -> scanner().scan(Path.of("clone"))).isInstanceOf(AnalysisException.class)
        .hasMessage("Gitleaks impossible à préparer : nombre de fichiers copiés illisible.");
  }

  @Test
  void anEmptyOrOversizedCountIsUnreadable() {
    for (String unreadable : List.of("", "1234567890\n", "-3\n", "1e3\n")) {
      preparation = unreadable;

      assertThatThrownBy(() -> scanner().scan(Path.of("clone"))).as(unreadable)
          .isInstanceOf(AnalysisException.class).hasMessageContaining("illisible");
    }
  }

  @Test
  void anEmptyCopyEndsUpNotEvaluatedNotClean() {
    preparation = "0\n";

    SecretFindings findings = scanner().scan(Path.of("clone"));

    assertThat(findings).isEqualTo(SecretFindings.none(0));
  }

  @Test
  void theCountIsTheLastLineWhateverComesBefore() {
    preparation = "avertissement\n\n 7 \n";

    assertThat(scanner().scan(Path.of("clone")).filesCopied()).isEqualTo(7);
  }

  @Test
  void exitCodeTwoGivesTheExamplesItCanRead() {
    gitleaks = new StepResult(2, false, "aws-access-token|/scan/src/conf.properties|1\n");

    assertThat(scanner().scan(Path.of("clone")).examples())
        .containsExactly(new SecretFinding("aws-access-token", "conf.properties", 1));
  }

  @Test
  void aPrettyOutputDoesNotHideASecret() {
    // Un dépôt ne peut pas faire croire à « aucun secret » par le texte : seul le code de sortie compte.
    gitleaks = new StepResult(2, false, "no leaks found\n");

    assertThat(scanner().scan(Path.of("clone")).found()).isTrue();
  }

  @Test
  void anyOtherExitCodeIsABreakdownNotAnAbsenceOfSecret() {
    gitleaks = new StepResult(1, false, "FTL stat /scan/src: no such file");

    assertThatThrownBy(() -> scanner().scan(Path.of("clone"))).isInstanceOf(AnalysisException.class)
        .hasMessage("Gitleaks a échoué (code 1).");
  }

  @Test
  void aTimeoutIsABreakdown() {
    gitleaks = new StepResult(137, true, "");

    assertThatThrownBy(() -> scanner().scan(Path.of("clone"))).isInstanceOf(AnalysisException.class)
        .hasMessageContaining("durée maximale");
  }

  @Test
  void cancelWithoutScanDoesNothing() {
    scanner().cancel();

    assertThat(commands).isEmpty();
  }

  @Test
  void createsTheRealScanner() {
    assertThat(GitleaksSecretScanner.create(GitleaksSettings.defaults(), ResourceLimits.DEFAULTS, warning -> { }))
        .isNotNull();
  }
}
