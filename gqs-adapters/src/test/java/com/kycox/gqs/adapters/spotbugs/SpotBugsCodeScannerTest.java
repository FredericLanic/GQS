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
package com.kycox.gqs.adapters.spotbugs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.adapters.docker.DockerCli;
import com.kycox.gqs.adapters.sandbox.DockerBuildOutputs;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.CodeFinding;
import com.kycox.gqs.core.CodeFindings;
import com.kycox.gqs.core.StepResult;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Le sens du code de sortie de SpotBugs : 0 il a travaillé (le rapport dit le reste), tout autre code est une panne. */
class SpotBugsCodeScannerTest {

  private static final DockerBuildOutputs OUTPUTS = new DockerBuildOutputs("build-volume");

  private StepResult spotBugs = new StepResult(0, false, "");

  private SpotBugsCodeScanner scanner() {
    DockerCli docker = (arguments, environment, timeout) ->
        arguments.getFirst().equals("run") ? spotBugs : new StepResult(0, false, "");
    return new SpotBugsCodeScanner(
        new SpotBugsContainer(docker, SpotBugsSettings.defaults(), ResourceLimits.DEFAULTS, warning -> { }));
  }

  @Test
  void noReportMeansNoClassRead() {
    assertThat(scanner().scan(OUTPUTS)).isEqualTo(CodeFindings.none(0));
  }

  @Test
  void aSummaryWithoutProblemMeansClassesReadAndNothingFound() {
    spotBugs = new StepResult(0, false, "<FindBugsSummary total_classes=\"30\" total_bugs=\"0\">\n");

    assertThat(scanner().scan(OUTPUTS)).isEqualTo(CodeFindings.none(30));
  }

  @Test
  void aProblemIsReportedWithItsLocation() {
    spotBugs = new StepResult(0, false, "<BugInstance type=\"REDOS\" priority=\"2\" rank=\"12\">\n"
        + "<SourceLine classname=\"a.B\" primary=\"true\" start=\"7\" end=\"7\">\n"
        + "<FindBugsSummary total_classes=\"30\" total_bugs=\"1\">\n");

    assertThat(scanner().scan(OUTPUTS)).isEqualTo(
        CodeFindings.found(0, 1, List.of(new CodeFinding("REDOS", "a.B:7", false)), 30));
  }

  @Test
  void aProblemWhosePriorityCannotBeReadCountsAsHighToStaySafe() {
    spotBugs = new StepResult(0, false, "<FindBugsSummary total_classes=\"30\" total_bugs=\"4\">\n");

    assertThat(scanner().scan(OUTPUTS)).isEqualTo(CodeFindings.found(4, 0, List.of(), 30));
  }

  @Test
  void anotherExitCodeIsAFailureThatDoesNotQuoteTheLog() {
    spotBugs = new StepResult(123, false, "<BugInstance type=\"X\" evil name from the repository");

    assertThatThrownBy(() -> scanner().scan(OUTPUTS)).isInstanceOf(AnalysisException.class)
        .hasMessage("SpotBugs a échoué (code 123).");
  }

  @Test
  void aTimeoutIsAFailure() {
    spotBugs = new StepResult(137, true, "");

    assertThatThrownBy(() -> scanner().scan(OUTPUTS)).isInstanceOf(AnalysisException.class)
        .hasMessage("SpotBugs a dépassé sa durée maximale.");
  }

  @Test
  void cancelDoesNothingWhenNothingIsRunning() {
    List<String> commands = new java.util.ArrayList<>();
    DockerCli docker = (arguments, environment, timeout) -> {
      commands.add(arguments.getFirst());
      return new StepResult(0, false, "");
    };

    new SpotBugsCodeScanner(
        new SpotBugsContainer(docker, SpotBugsSettings.defaults(), ResourceLimits.DEFAULTS, warning -> { })).cancel();

    assertThat(commands).isEmpty();
  }
}
