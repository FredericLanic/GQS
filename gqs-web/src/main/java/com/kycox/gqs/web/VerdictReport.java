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
import com.kycox.gqs.core.CheckStatus;
import com.kycox.gqs.core.Judgement;
import com.kycox.gqs.core.QualityMeasures;
import com.kycox.gqs.core.Rating;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.RequestState;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Le rapport JSON d'une demande jugée, relu. Il vient d'un fichier que l'on a pu modifier : il est lu en entier ou pas
 * du tout, et seulement s'il dit la même chose que la file.
 */
record VerdictReport(Judgement judgement, QualityMeasures measures) {

  /** Le seul format compris ; il change quand un champ ou une valeur change de sens. */
  static final int FORMAT = 2;

  /** @return vide si le rapport est abîmé, d'un autre format, ou contredit la file */
  static Optional<VerdictReport> read(RepositoryUrl repository, RequestState.Judged judged, JsonMapper mapper) {
    try {
      JsonNode root = mapper.readTree(judged.report());
      if (root.required("format").intValue() != FORMAT) {
        return Optional.empty();
      }
      VerdictReport report = new VerdictReport(new Judgement(checks(root.required("checks"))),
          measures(root.required("global")));
      return report.agreesWith(repository, judged, root) ? Optional.of(report) : Optional.empty();
    } catch (JacksonException | IllegalArgumentException _) {
      return Optional.empty();
    }
  }

  /** Le verdict est recalculé à partir des contrôles : un état changé à la main qui le modifierait ne passe pas inaperçu. */
  private boolean agreesWith(RepositoryUrl repository, RequestState.Judged judged, JsonNode root) {
    return text(root, "repository").equals(repository.toString())
        && text(root, "commit").equals(judged.commit().value())
        && text(root, "verdict").equals(judged.verdict().name())
        && judgement.verdict() == judged.verdict();
  }

  private static List<CheckResult> checks(JsonNode nodes) {
    if (!nodes.isArray()) {
      throw new IllegalArgumentException("Les contrôles ne sont pas une liste.");
    }
    List<CheckResult> checks = new ArrayList<>();
    for (JsonNode node : nodes) {
      checks.add(new CheckResult(text(node, "scope"), text(node, "name"), CheckStatus.valueOf(text(node, "status")),
          percent(node, "actual"), percent(node, "threshold"), text(node, "detail")));
    }
    return checks;
  }

  private static QualityMeasures measures(JsonNode node) {
    OptionalDouble coverage = percent(node, "coverage");
    return new QualityMeasures(coverage.isPresent() ? Optional.of(coverage.getAsDouble()) : Optional.empty(),
        node.required("duplication").doubleValue(), count(node, "linesOfCode"), count(node, "bugs"),
        count(node, "vulnerabilities"), count(node, "hotspotsToReview"), rating(node, "reliability"),
        rating(node, "security"), rating(node, "maintainability"), lines(node.required("linesByLanguage")));
  }

  private static Map<String, Integer> lines(JsonNode languages) {
    if (!languages.isObject()) {
      throw new IllegalArgumentException("Les lignes par langage ne sont pas un objet.");
    }
    Map<String, Integer> lines = new LinkedHashMap<>();
    for (Map.Entry<String, JsonNode> language : languages.properties()) {
      lines.put(language.getKey(), count(languages, language.getKey()));
    }
    return lines;
  }

  /** Une mesure absente s'écrit {@code null} : elle reste absente, jamais zéro. */
  private static OptionalDouble percent(JsonNode node, String name) {
    JsonNode value = node.required(name);
    if (value.isNull()) {
      return OptionalDouble.empty();
    }
    double percent = value.doubleValue();
    if (percent < 0 || percent > 100) {
      throw new IllegalArgumentException("Hors de 0 à 100 : " + name);
    }
    return OptionalDouble.of(percent);
  }

  private static int count(JsonNode node, String name) {
    int count = node.required(name).intValue();
    if (count < 0) {
      throw new IllegalArgumentException("Négatif : " + name);
    }
    return count;
  }

  private static Rating rating(JsonNode node, String name) {
    return Rating.valueOf(text(node, name));
  }

  private static String text(JsonNode node, String name) {
    JsonNode value = node.required(name);
    if (!value.isString()) {
      throw new IllegalArgumentException("Pas un texte : " + name);
    }
    return value.stringValue();
  }
}
