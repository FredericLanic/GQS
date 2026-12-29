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
package com.kycox.gqs.web;

import com.kycox.gqs.core.CheckResult;
import com.kycox.gqs.core.CodeSecurityCheck;
import com.kycox.gqs.core.CoverageCheck;
import com.kycox.gqs.core.LibraryCheck;
import com.kycox.gqs.core.QualityChecks;
import com.kycox.gqs.core.QualityMeasures;
import com.kycox.gqs.core.SecretCheck;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalDouble;

/** Le détail d'un verdict, prêt à afficher. Les méthodes sont publiques pour Thymeleaf, qui n'appelle pas les autres. */
record VerdictView(List<Check> checks, List<Measure> measures) {

  private static final String NOT_MEASURED = "non mesurée";

  private static final Map<String, String> CHECK_NAMES = Map.of(
      QualityChecks.GATE, "Barrière Sonar",
      CoverageCheck.NAME, "Couverture",
      SecretCheck.NAME, "Secrets",
      LibraryCheck.NAME, "Bibliothèques",
      CodeSecurityCheck.NAME, "Sécurité du code");

  /** Les portées des contrôles et les clés de langage de Sonar. */
  private static final Map<String, String> SCOPE_NAMES = Map.of(
      CheckResult.GLOBAL, "Dépôt entier",
      "java", "Java",
      "typescript", "TypeScript",
      "ts", "TypeScript");

  /** @param measure la valeur et son seuil, vide si le contrôle n'est pas un nombre */
  record Check(String name, String scope, CheckLabel label, String measure, String detail) {
  }

  record Measure(String name, String value) {
  }

  static VerdictView of(VerdictReport report) {
    List<Check> checks = report.judgement().checks().stream().map(VerdictView::check)
        .sorted(Comparator.comparing(Check::label)).toList();
    return new VerdictView(checks, measures(report.measures()));
  }

  private static Check check(CheckResult result) {
    return new Check(CHECK_NAMES.getOrDefault(result.name(), result.name()), scope(result.scope()),
        CheckLabel.of(result.status()), measure(result), result.detail());
  }

  private static String measure(CheckResult result) {
    if (result.threshold().isEmpty()) {
      return "";
    }
    return percent(result.actual()) + " (minimum " + percent(result.threshold()) + ")";
  }

  private static List<Measure> measures(QualityMeasures measures) {
    return List.of(
        new Measure("Couverture", percent(measures.coverageValue())),
        new Measure("Duplication", percent(OptionalDouble.of(measures.duplication()))),
        new Measure("Lignes de code", lines(measures)),
        new Measure("Bugs", count(measures.bugs())),
        new Measure("Vulnérabilités", count(measures.vulnerabilities())),
        new Measure("Points sensibles à revoir", count(measures.hotspotsToReview())),
        new Measure("Fiabilité", measures.reliability().name()),
        new Measure("Sécurité", measures.security().name()),
        new Measure("Maintenabilité", measures.maintainability().name()));
  }

  private static String lines(QualityMeasures measures) {
    List<String> languages = measures.linesByLanguage().entrySet().stream()
        .map(language -> scope(language.getKey()) + " " + count(language.getValue())).toList();
    return count(measures.linesOfCode()) + (languages.isEmpty() ? "" : " (" + String.join(", ", languages) + ")");
  }

  /** Un nom inconnu reste tel quel : mieux vaut un mot anglais qu'un contrôle caché. */
  private static String scope(String key) {
    return SCOPE_NAMES.getOrDefault(key, key);
  }

  private static String percent(OptionalDouble value) {
    return value.isPresent() ? String.format(Locale.FRANCE, "%.1f %%", value.getAsDouble()) : NOT_MEASURED;
  }

  private static String count(int value) {
    return String.format(Locale.FRANCE, "%,d", value);
  }
}
