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
import com.kycox.gqs.core.CheckStatus;
import com.kycox.gqs.core.CoverageCounts;
import com.kycox.gqs.core.GateCondition;
import com.kycox.gqs.core.GateStatus;
import com.kycox.gqs.core.Judgement;
import com.kycox.gqs.core.QualityMeasures;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.Verdict;
import java.io.PrintWriter;
import java.util.Locale;
import java.util.stream.Collectors;

/** Ce que {@code gqs analyse} écrit du rapport de Sonar. */
final class QualityReportPrinter {

  private QualityReportPrinter() {
  }

  static void print(PrintWriter out, QualityReport report) {
    QualityMeasures measures = report.measures();
    out.println("Sonar   : barrière « GQS » " + (report.gate() == GateStatus.PASSED ? "réussie" : "refusée"));
    for (GateCondition condition : report.conditions()) {
      if (!condition.met()) {
        out.println("          refusée : " + condition.metric() + " = " + shown(condition.actual())
            + " (seuil " + condition.threshold() + ")");
      }
    }
    out.println("          Couverture  : " + measures.coverage().map(QualityReportPrinter::percent)
        .orElse("absente (aucun rapport de couverture lu : la barrière ne la voit pas)"));
    if (!measures.coverageByLanguage().isEmpty()) {
      out.println("          Par langage : " + coverages(measures));
    }
    out.println("          Duplication : " + percent(measures.duplication()));
    out.println("          Code        : " + measures.linesOfCode() + " lignes" + languages(measures));
    out.println("          Bugs " + measures.bugs() + ", vulnérabilités " + measures.vulnerabilities()
        + ", points sensibles à revoir " + measures.hotspotsToReview());
    out.println("          Notes       : fiabilité " + measures.reliability() + ", sécurité " + measures.security()
        + ", maintenabilité " + measures.maintainability());
    out.println("          Détail      : " + report.dashboard());
  }

  /** Le résultat de la recherche de secrets, en une ligne : le détail est dans le verdict. */
  static void printSecrets(PrintWriter out, CheckResult secrets) {
    printSearch(out, "Secrets", secrets, "aucun trouvé (Gitleaks ; ", "trouvés, voir le verdict", "non évalués");
  }

  /** Le résultat de la recherche de bibliothèques vulnérables, en une ligne : le détail est dans le verdict. */
  static void printLibraries(PrintWriter out, CheckResult libraries) {
    printSearch(out, "Bibliothèques", libraries, "aucune faille haute ou critique (Trivy ; ",
        "vulnérables, voir le verdict", "non évaluées");
  }

  /** Le résultat de la recherche de problèmes de sécurité dans le code Java, en une ligne : le détail est dans le verdict. */
  static void printCodeSecurity(PrintWriter out, CheckResult code) {
    printSearch(out, "Code Java", code, "aucun problème de sécurité (SpotBugs ; ",
        "problèmes de sécurité, voir le verdict", "non évalué");
  }

  private static void printSearch(PrintWriter out, String subject, CheckResult check, String passedStart,
      String failed, String notEvaluated) {
    out.println(subject + " : " + switch (check.status()) {
      case PASSED -> passedStart + check.detail() + ")";
      case WARNING -> "des avertissements, voir le verdict";
      case FAILED -> failed;
      case NOT_EVALUATED -> notEvaluated + " (" + check.detail() + ")";
    });
  }

  static void printVerdict(PrintWriter out, Judgement judgement) {
    out.println("Verdict : " + label(judgement.verdict()));
    for (CheckResult reason : judgement.reasons()) {
      out.println("          " + reason.scope() + " / " + reason.name() + " : "
          + (reason.status() == CheckStatus.FAILED ? "échec" : "non évalué") + numbers(reason)
          + (reason.detail().isEmpty() ? "" : " : " + reason.detail()));
    }
    for (CheckResult warning : judgement.warnings()) {
      out.println("          " + warning.scope() + " / " + warning.name() + " : avertissement : " + warning.detail());
    }
  }

  static String label(Verdict verdict) {
    return switch (verdict) {
      case PUBLISHABLE -> "publiable";
      case PUBLISHABLE_WITH_WARNINGS -> "publiable avec avertissements";
      case REJECTED -> "refusé";
      case UNCERTAIN -> "incertain (une mesure manque ou n'est pas évaluée)";
    };
  }

  private static String numbers(CheckResult check) {
    if (check.actual().isEmpty() || check.threshold().isEmpty()) {
      return "";
    }
    return " (" + percent(check.actual().getAsDouble()) + ", minimum " + percent(check.threshold().getAsDouble()) + ")";
  }

  /** Les langages que Sonar a réellement jugés : le TypeScript d'un module non reconnu n'y figure pas. */
  private static String languages(QualityMeasures measures) {
    if (measures.linesByLanguage().isEmpty()) {
      return "";
    }
    return " (" + measures.linesByLanguage().entrySet().stream()
        .map(entry -> entry.getKey() + " " + entry.getValue())
        .collect(Collectors.joining(", ")) + ")";
  }

  /** La couverture de chaque langage que Sonar a mesuré (le verdict ne juge que java et typescript). */
  private static String coverages(QualityMeasures measures) {
    return measures.coverageByLanguage().entrySet().stream()
        .map(entry -> entry.getKey() + " " + coverage(entry.getValue()))
        .collect(Collectors.joining(", "));
  }

  private static String coverage(CoverageCounts counts) {
    return counts.percent().isPresent() ? percent(counts.percent().getAsDouble()) : "rien à couvrir";
  }

  private static String percent(double value) {
    return String.format(Locale.FRANCE, "%.1f %%", value);
  }

  private static String shown(String value) {
    return value.isEmpty() ? "aucune mesure" : value;
  }
}
