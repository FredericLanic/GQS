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
package com.kycox.gqs.cli;

import com.kycox.gqs.core.CheckResult;
import com.kycox.gqs.core.ClonedRepository;
import com.kycox.gqs.core.DetectionSource;
import com.kycox.gqs.core.Judgement;
import com.kycox.gqs.core.ProjectDescription;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.analysis.AnalysisListener;
import java.io.PrintWriter;
import java.util.List;
import picocli.CommandLine;

/** Écrit dans le terminal ce qu'une analyse annonce. */
final class ConsoleAnalysisListener implements AnalysisListener {

  /** Ce qui suffit en général à comprendre un échec. */
  private static final int SHOWN_LINES = 40;

  private final PrintWriter out;
  private final PrintWriter err;

  ConsoleAnalysisListener(CommandLine console) {
    this.out = console.getOut();
    this.err = console.getErr();
  }

  @Override
  public void projectFetched(ClonedRepository repository, ProjectDescription project) {
    out.println("Dépôt   : " + repository.url());
    out.println("Commit  : " + repository.commit().value());
    out.println("Projet  : Maven, Java " + project.java().version() + " (" + origin(project.javaSource()) + ")"
        + profiles(project));
    out.println("Le build et les tests prennent plusieurs minutes : l'avancement est écrit sur la sortie d'erreur.");
  }

  @Override
  public void buildSucceeded() {
    out.println("Build   : réussi, tests compris");
  }

  @Override
  public void buildFailed(String output, String reason) {
    lastLines(output).forEach(err::println);
    err.println("Build   : " + reason);
  }

  @Override
  public void sonarReported(QualityReport report) {
    QualityReportPrinter.print(out, report);
  }

  @Override
  public void secretsChecked(CheckResult check) {
    QualityReportPrinter.printSecrets(out, check);
  }

  @Override
  public void librariesChecked(CheckResult check) {
    QualityReportPrinter.printLibraries(out, check);
  }

  @Override
  public void codeSecurityChecked(CheckResult check) {
    QualityReportPrinter.printCodeSecurity(out, check);
  }

  @Override
  public void judged(Judgement judgement) {
    QualityReportPrinter.printVerdict(out, judgement);
  }

  @Override
  public void interrupting() {
    err.println("Analyse interrompue : nettoyage en cours.");
  }

  private static String origin(DetectionSource source) {
    return switch (source) {
      case GQS_YML -> "demandé par gqs.yml";
      case POM -> "lu dans pom.xml";
      case DEFAULT -> "choix par défaut : le dépôt ne l'indique pas";
    };
  }

  private static String profiles(ProjectDescription project) {
    return project.mavenProfiles().isEmpty() ? "" : ", profils " + String.join(", ", project.mavenProfiles());
  }

  private static List<String> lastLines(String output) {
    List<String> lines = output.lines().toList();
    return lines.subList(Math.max(0, lines.size() - SHOWN_LINES), lines.size());
  }
}
