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
package com.kycox.gqs.adapters.verdict;

import com.kycox.gqs.core.CheckResult;
import com.kycox.gqs.core.Judgement;
import com.kycox.gqs.core.QualityMeasures;
import java.util.Map;
import java.util.OptionalDouble;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Met en forme le verdict en JSON. Le format est numéroté : un lecteur (la file d'attente, le web) peut refuser un format
 * qu'il ne connaît pas. Une valeur absente s'écrit {@code null}, jamais zéro. La couverture d'un contrôle est arrondie
 * à une décimale (celle qui est comparée au seuil) ; {@code global.coverage} est la valeur de Sonar, non arrondie.
 */
public final class VerdictJson {

  /**
   * Le numéro du format ; il change quand un champ change de sens ou disparaît, ou qu'une valeur apparaît : le format 2
   * ajoute le verdict {@code PUBLISHABLE_WITH_WARNINGS} et l'état de contrôle {@code WARNING}.
   */
  public static final int FORMAT = 2;

  private final JsonMapper json = JsonMapper.builder().build();

  /**
   * @param repository l'adresse du dépôt jugé
   * @param commit     le commit jugé
   */
  public String render(String repository, String commit, Judgement judgement, QualityMeasures measures) {
    ObjectNode root = json.createObjectNode();
    root.put("format", FORMAT);
    root.put("repository", repository);
    root.put("commit", commit);
    root.put("verdict", judgement.verdict().name());
    root.put("exitCode", judgement.exitCode());
    ArrayNode checks = root.putArray("checks");
    judgement.checks().forEach(check -> check(checks.addObject(), check));
    measures(root.putObject("global"), measures);
    return json.writerWithDefaultPrettyPrinter().writeValueAsString(root);
  }

  private static void check(ObjectNode node, CheckResult check) {
    node.put("scope", check.scope());
    node.put("name", check.name());
    node.put("status", check.status().name());
    number(node, "actual", check.actual());
    number(node, "threshold", check.threshold());
    node.put("detail", check.detail());
  }

  private static void measures(ObjectNode node, QualityMeasures measures) {
    number(node, "coverage", measures.coverageValue());
    node.put("duplication", measures.duplication());
    node.put("linesOfCode", measures.linesOfCode());
    node.put("bugs", measures.bugs());
    node.put("vulnerabilities", measures.vulnerabilities());
    node.put("hotspotsToReview", measures.hotspotsToReview());
    node.put("reliability", measures.reliability().name());
    node.put("security", measures.security().name());
    node.put("maintainability", measures.maintainability().name());
    ObjectNode languages = node.putObject("linesByLanguage");
    for (Map.Entry<String, Integer> entry : measures.linesByLanguage().entrySet()) {
      languages.put(entry.getKey(), entry.getValue());
    }
  }

  private static void number(ObjectNode node, String name, OptionalDouble value) {
    if (value.isPresent()) {
      node.put(name, value.getAsDouble());
    } else {
      node.putNull(name);
    }
  }
}
