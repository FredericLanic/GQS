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

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.core.CheckResult;
import com.kycox.gqs.core.CheckStatus;
import com.kycox.gqs.core.Judgement;
import com.kycox.gqs.core.QualityMeasures;
import com.kycox.gqs.core.Rating;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class VerdictJsonTest {

  private static final JsonMapper PARSER = JsonMapper.builder().build();

  private static QualityMeasures measures(Optional<Double> coverage, Map<String, Integer> languages) {
    return new QualityMeasures(coverage, 1.5, 18482, 0, 2, 3, Rating.A, Rating.B, Rating.C, languages);
  }

  private static JsonNode written(Judgement judgement, QualityMeasures measures) {
    return PARSER.readTree(new VerdictJson().render("https://github.com/a/b", "abc123", judgement, measures));
  }

  @Test
  void writesTheVerdictItsChecksAndTheGlobalMeasures() {
    Map<String, Integer> languages = new LinkedHashMap<>();
    languages.put("java", 15939);
    languages.put("ts", 2543);
    Judgement judgement = new Judgement(List.of(
        new CheckResult("global", "coverage", CheckStatus.PASSED, OptionalDouble.of(97.1), OptionalDouble.of(80.0), "")));

    JsonNode root = written(judgement, measures(Optional.of(97.1), languages));

    assertThat(root.get("format").asInt()).isEqualTo(VerdictJson.FORMAT);
    assertThat(root.get("repository").asString()).isEqualTo("https://github.com/a/b");
    assertThat(root.get("commit").asString()).isEqualTo("abc123");
    assertThat(root.get("verdict").asString()).isEqualTo("PUBLISHABLE");
    assertThat(root.get("exitCode").asInt()).isZero();
    JsonNode check = root.get("checks").get(0);
    assertThat(check.get("scope").asString()).isEqualTo("global");
    assertThat(check.get("name").asString()).isEqualTo("coverage");
    assertThat(check.get("status").asString()).isEqualTo("PASSED");
    assertThat(check.get("actual").asDouble()).isEqualTo(97.1);
    assertThat(check.get("threshold").asDouble()).isEqualTo(80.0);
    assertThat(check.get("detail").asString()).isEmpty();
    JsonNode global = root.get("global");
    assertThat(global.get("coverage").asDouble()).isEqualTo(97.1);
    assertThat(global.get("duplication").asDouble()).isEqualTo(1.5);
    assertThat(global.get("linesOfCode").asInt()).isEqualTo(18482);
    assertThat(global.get("bugs").asInt()).isZero();
    assertThat(global.get("vulnerabilities").asInt()).isEqualTo(2);
    assertThat(global.get("hotspotsToReview").asInt()).isEqualTo(3);
    assertThat(global.get("reliability").asString()).isEqualTo("A");
    assertThat(global.get("security").asString()).isEqualTo("B");
    assertThat(global.get("maintainability").asString()).isEqualTo("C");
    assertThat(global.get("linesByLanguage").get("java").asInt()).isEqualTo(15939);
    assertThat(global.get("linesByLanguage").get("ts").asInt()).isEqualTo(2543);
  }

  @Test
  void aWarningIsWrittenWithItsOwnVerdictAndStatusAndExitsWithZero() {
    Judgement judgement = new Judgement(List.of(new CheckResult("java", "security", CheckStatus.WARNING,
        OptionalDouble.empty(), OptionalDouble.empty(), "2 problèmes de sécurité de priorité moyenne à relire")));

    JsonNode root = written(judgement, measures(Optional.of(97.1), Map.of()));

    assertThat(root.get("format").asInt()).isEqualTo(2);
    assertThat(root.get("verdict").asString()).isEqualTo("PUBLISHABLE_WITH_WARNINGS");
    assertThat(root.get("exitCode").asInt()).isZero();
    assertThat(root.get("checks").get(0).get("status").asString()).isEqualTo("WARNING");
    assertThat(root.get("checks").get(0).get("detail").asString()).contains("priorité moyenne");
  }

  @Test
  void anAbsentValueIsWrittenAsNullNeverAsZero() {
    Judgement judgement = new Judgement(List.of(new CheckResult("global", "coverage", CheckStatus.NOT_EVALUATED,
        OptionalDouble.empty(), OptionalDouble.of(80.0), "aucun rapport de couverture lu")));

    JsonNode root = written(judgement, measures(Optional.empty(), Map.of()));

    assertThat(root.get("verdict").asString()).isEqualTo("UNCERTAIN");
    assertThat(root.get("exitCode").asInt()).isEqualTo(1);
    assertThat(root.get("checks").get(0).get("actual").isNull()).isTrue();
    assertThat(root.get("global").get("coverage").isNull()).isTrue();
    assertThat(root.get("global").get("linesByLanguage").size()).isZero();
  }
}
