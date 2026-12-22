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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.adapters.docker.DockerCli;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.LibraryFinding;
import com.kycox.gqs.core.LibraryFindings;
import com.kycox.gqs.core.StepResult;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Le sens du code de sortie de Trivy : 0 aucune faille, 7 au moins une, le reste est une panne. */
class TrivyLibraryScannerTest {

  private StepResult trivy = new StepResult(0, false, "");
  private String preparation = "12\n";
  private final List<String> commands = new ArrayList<>();

  private TrivyLibraryScanner scanner() {
    DockerCli docker = (arguments, environment, timeout) -> {
      commands.add(String.join(" ", arguments));
      if (arguments.getFirst().equals("start")) {
        return new StepResult(0, false, preparation);
      }
      boolean scan = arguments.getFirst().equals("run") && arguments.contains("fs");
      return scan ? trivy : new StepResult(0, false, "");
    };
    return new TrivyLibraryScanner(
        new TrivyContainer(docker, TrivySettings.defaults(), ResourceLimits.DEFAULTS, warning -> { }));
  }

  @Test
  void exitCodeZeroMeansNoFailure() {
    assertThat(scanner().scan(Path.of("clone"))).isEqualTo(LibraryFindings.none(12));
  }

  @Test
  void exitCodeSevenReadsTheFindings() {
    trivy = new StepResult(7, false, "CVE-2021-44228|org.apache.logging.log4j:log4j-core|CRITICAL\n");

    LibraryFindings findings = scanner().scan(Path.of("clone"));

    assertThat(findings.found()).isTrue();
    assertThat(findings.examples()).containsExactly(
        new LibraryFinding("CVE-2021-44228", "org.apache.logging.log4j:log4j-core", true));
    assertThat(findings.filesCopied()).isEqualTo(12);
  }

  @Test
  void exitCodeSevenIsAFailureWhateverTheOutputSays() {
    trivy = new StepResult(7, false, "n'importe quoi");

    LibraryFindings findings = scanner().scan(Path.of("clone"));

    assertThat(findings.found()).isTrue();
    assertThat(findings.examples()).isEmpty();
  }

  @Test
  void anOutputWithoutAnExitCodeOfSevenIsNotAFinding() {
    trivy = new StepResult(0, false, "CVE-2021-44228|lodash|CRITICAL\n");

    assertThat(scanner().scan(Path.of("clone")).found()).isFalse();
  }

  @Test
  void anotherExitCodeIsAFailureThatNeverQuotesTheLog() {
    trivy = new StepResult(1, false, "FATAL /scan/src/secret-name.txt");

    assertThatThrownBy(() -> scanner().scan(Path.of("clone"))).isInstanceOf(AnalysisException.class)
        .hasMessage("Trivy a échoué (code 1).");
  }

  @Test
  void aTimeoutIsAFailure() {
    trivy = new StepResult(-1, true, "");

    assertThatThrownBy(() -> scanner().scan(Path.of("clone"))).isInstanceOf(AnalysisException.class)
        .hasMessage("Trivy a dépassé sa durée maximale.");
  }

  @Test
  void anUnreadableCountMeansThePreparationDidNotDoWhatWeThink() {
    preparation = "plus de place\n";

    assertThatThrownBy(() -> scanner().scan(Path.of("clone"))).isInstanceOf(AnalysisException.class)
        .hasMessage("Trivy impossible à préparer : nombre de fichiers copiés illisible.");
  }

  @Test
  void cancelDoesNothingWhenNothingRuns() {
    scanner().cancel();

    assertThat(commands).isEmpty();
  }
}
