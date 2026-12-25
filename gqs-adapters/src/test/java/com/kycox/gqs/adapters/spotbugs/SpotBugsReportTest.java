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

import com.kycox.gqs.core.CodeFinding;
import java.util.List;
import org.junit.jupiter.api.Test;

class SpotBugsReportTest {

  private static final String BUG = "<BugInstance type=\"SQL_INJECTION_JDBC\" priority=\"%d\" rank=\"12\""
      + " abbrev=\"SECSQLIJDBC\" category=\"SECURITY\" instanceHash=\"e7\" cweid=\"89\">";
  private static final String LOCATION = "<SourceLine classname=\"%s\" primary=\"true\" start=\"%d\" end=\"%d\""
      + " startBytecode=\"4\" endBytecode=\"4\" sourcefile=\"Dao.java\" sourcepath=\"Dao.java\">";
  private static final String SUMMARY = "<FindBugsSummary timestamp=\"x\" total_classes=\"%d\" referenced_classes=\"28\""
      + " total_bugs=\"%d\" total_size=\"10\">";

  private static String bug(int priority, String type, String className, int line) {
    return BUG.formatted(priority).replace("SQL_INJECTION_JDBC", type) + "\n  "
        + LOCATION.formatted(className, line, line) + "\n";
  }

  @Test
  void readsTheProblemsTheirLocationAndTheSummary() {
    String report = bug(2, "SQL_INJECTION_JDBC", "com.example.Dao", 42)
        + bug(1, "COMMAND_INJECTION", "com.example.Shell$Inner", 9) + SUMMARY.formatted(30, 2);

    SpotBugsReport.Summary summary = SpotBugsReport.read(report);

    assertThat(summary.classesRead()).isEqualTo(30);
    assertThat(summary.bugs()).isEqualTo(2);
    assertThat(summary.high()).isEqualTo(1);
    assertThat(summary.medium()).isEqualTo(1);
    assertThat(summary.examples()).containsExactly(
        new CodeFinding("SQL_INJECTION_JDBC", "com.example.Dao:42", false),
        new CodeFinding("COMMAND_INJECTION", "com.example.Shell$Inner:9", true));
  }

  @Test
  void anEmptyReportMeansNoClassAndNoProblem() {
    SpotBugsReport.Summary summary = SpotBugsReport.read("");

    assertThat(summary).isEqualTo(new SpotBugsReport.Summary(0, 0, 0, 0, List.of()));
  }

  @Test
  void aSummaryAloneMeansClassesReadAndNothingFound() {
    SpotBugsReport.Summary summary = SpotBugsReport.read(SUMMARY.formatted(12, 0));

    assertThat(summary).isEqualTo(new SpotBugsReport.Summary(12, 0, 0, 0, List.of()));
  }

  @Test
  void aProblemWithoutReadableLineIsStillKnown() {
    SpotBugsReport.Summary summary = SpotBugsReport.read(
        BUG.formatted(2) + "\n" + SUMMARY.formatted(3, 1));

    assertThat(summary.examples()).containsExactly(
        new CodeFinding("SQL_INJECTION_JDBC", SpotBugsReport.UNKNOWN_LOCATION, false));
    assertThat(summary.bugs()).isEqualTo(1);
  }

  @Test
  void aClassNameThatIsNotSoberIsNotKept() {
    String report = bug(2, "SQL_INJECTION_JDBC", "com.example.Dao\u001b[31m", 42) + SUMMARY.formatted(3, 1);

    SpotBugsReport.Summary summary = SpotBugsReport.read(report);

    assertThat(summary.examples()).containsExactly(
        new CodeFinding("SQL_INJECTION_JDBC", SpotBugsReport.UNKNOWN_LOCATION, false));
    assertThat(summary.bugs()).isEqualTo(1);
  }

  @Test
  void aReportCutAtTheBeginningIsReadFromWhereItStarts() {
    String report = "SpotBugs=\"x\" priority=\"2\" rank=\"12\">\n" + LOCATION.formatted("a.B", 1, 1) + "\n"
        + bug(1, "REDOS", "com.example.Pattern", 7) + SUMMARY.formatted(5, 2);

    SpotBugsReport.Summary summary = SpotBugsReport.read(report);

    assertThat(summary.examples()).containsExactly(new CodeFinding("REDOS", "com.example.Pattern:7", true));
    assertThat(summary.bugs()).isEqualTo(2);
  }

  @Test
  void onlyTheFirstExamplesAreKept() {
    StringBuilder report = new StringBuilder();
    for (int number = 1; number <= SpotBugsReport.MAXIMUM_EXAMPLES + 5; number++) {
      report.append(bug(2, "REDOS", "a.B", number));
    }

    SpotBugsReport.Summary summary = SpotBugsReport.read(report.toString());

    assertThat(summary.examples()).hasSize(SpotBugsReport.MAXIMUM_EXAMPLES);
    assertThat(summary.medium()).isEqualTo(SpotBugsReport.MAXIMUM_EXAMPLES + 5);
  }

  @Test
  void aHighProblemAfterManyMediumOnesIsStillCountedAndKept() {
    StringBuilder report = new StringBuilder();
    for (int number = 1; number <= SpotBugsReport.MAXIMUM_EXAMPLES + 5; number++) {
      report.append(bug(2, "REDOS", "a.B", number));
    }
    report.append(bug(1, "COMMAND_INJECTION", "a.C", 3));

    SpotBugsReport.Summary summary = SpotBugsReport.read(report.toString());

    assertThat(summary.high()).isEqualTo(1);
    assertThat(summary.examples()).contains(new CodeFinding("COMMAND_INJECTION", "a.C:3", true));
  }

  @Test
  void aPriorityOtherThanHighOrMediumIsIgnored() {
    SpotBugsReport.Summary summary = SpotBugsReport.read(bug(3, "REDOS", "a.B", 1));

    assertThat(summary.examples()).isEmpty();
  }
}
