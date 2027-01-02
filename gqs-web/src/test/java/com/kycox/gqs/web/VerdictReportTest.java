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

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.adapters.verdict.VerdictJson;
import com.kycox.gqs.core.CheckResult;
import com.kycox.gqs.core.CheckStatus;
import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.Judgement;
import com.kycox.gqs.core.QualityMeasures;
import com.kycox.gqs.core.Rating;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.RequestState;
import com.kycox.gqs.core.Verdict;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

/** Les rapports sont écrits par le vrai {@link VerdictJson} : s'il change de format, ces tests échouent. */
class VerdictReportTest {

  private static final RepositoryUrl REPOSITORY = new RepositoryUrl("owner", "repo");
  private static final CommitSha COMMIT = new CommitSha("b9f40e4b637c21843db7714c10d32a7980e495c2");

  @Test
  void readsBackWhatGqsWrites() {
    Judgement judgement = new Judgement(List.of(
        check("global", "gate", CheckStatus.FAILED, "new_coverage = 12 (seuil 80)"),
        coverage("java", CheckStatus.NOT_EVALUATED, OptionalDouble.empty()),
        coverage("global", CheckStatus.PASSED, OptionalDouble.of(96.8))));
    QualityMeasures measures = measures(Optional.of(96.8));

    VerdictReport report = read(judgement.verdict(), written(judgement, measures)).orElseThrow();

    assertThat(VerdictReport.FORMAT).isEqualTo(VerdictJson.FORMAT);
    assertThat(report).isEqualTo(new VerdictReport(judgement, measures));
  }

  @Test
  void showsWhatBlocksFirst() {
    Judgement judgement = new Judgement(List.of(
        coverage("global", CheckStatus.PASSED, OptionalDouble.of(96.8)),
        check("java", "security", CheckStatus.WARNING, "1 problème à relire"),
        coverage("typescript", CheckStatus.NOT_EVALUATED, OptionalDouble.empty()),
        check("global", "secrets", CheckStatus.FAILED, "1 secret"),
        check("rust", "licences", CheckStatus.PASSED, "")));

    VerdictView view = VerdictView.of(new VerdictReport(judgement, measures(Optional.empty())));

    assertThat(view.checks()).containsExactly(
        new VerdictView.Check("Secrets", "Dépôt entier", CheckLabel.FAILED, "", "1 secret"),
        new VerdictView.Check("Couverture", "TypeScript", CheckLabel.NOT_EVALUATED,
            "non mesurée (minimum 80,0 %)", ""),
        new VerdictView.Check("Sécurité du code", "Java", CheckLabel.WARNING, "", "1 problème à relire"),
        new VerdictView.Check("Couverture", "Dépôt entier", CheckLabel.PASSED, "96,8 % (minimum 80,0 %)", ""),
        new VerdictView.Check("licences", "rust", CheckLabel.PASSED, "", ""));
  }

  @Test
  void neverShowsAMissingMeasureAsZero() {
    Judgement judgement = new Judgement(List.of());

    VerdictView view = VerdictView.of(new VerdictReport(judgement, measures(Optional.empty())));

    assertThat(view.measures()).contains(new VerdictView.Measure("Couverture", "non mesurée"),
        new VerdictView.Measure("Duplication", "1,5 %"), new VerdictView.Measure("Bugs", "0"),
        new VerdictView.Measure("Sécurité", "B"));
    assertThat(view.measures().get(2).value()).matches("18.482 \\(Java 15.939, TypeScript 2.500, xml 43\\)");
  }

  @Test
  void showsTheLinesAloneWithoutTheirLanguages() {
    QualityMeasures measures = new QualityMeasures(Optional.empty(), 0, 12, 0, 0, 0, Rating.A, Rating.A, Rating.A);

    VerdictView view = VerdictView.of(new VerdictReport(new Judgement(List.of()), measures));

    assertThat(view.measures().get(2)).isEqualTo(new VerdictView.Measure("Lignes de code", "12"));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "null", "[]", "{}", "12", "ce n'est pas du JSON", "{\"format\":\"2\"}"})
  void refusesWhatIsNotAReport(String report) {
    assertThat(read(Verdict.PUBLISHABLE, report)).isEmpty();
  }

  /** Une seule valeur changée suffit : le détail est montré en entier ou pas du tout. */
  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {
      "\"format\":2|\"format\":1",
      "\"format\":2|\"format\":3",
      "owner/repo|owner/autre",
      "b9f40e4b|00000000",
      "\"verdict\":\"PUBLISHABLE\"|\"verdict\":\"REJECTED\"",
      "\"status\":\"PASSED\"|\"status\":\"FAILED\"",
      "\"status\":\"PASSED\"|\"status\":\"SUPER\"",
      "\"name\":\"coverage\"|\"name\":\"\"",
      "\"name\":\"coverage\"|\"nom\":\"coverage\"",
      "\"repository\":\"owner/repo\"|\"repository\":null",
      "\"commit\":\"b9f40e4b637c21843db7714c10d32a7980e495c2\"|\"commit\":null",
      "\"verdict\":\"PUBLISHABLE\"|\"verdict\":null",
      "\"status\":\"PASSED\"|\"status\":null",
      "\"detail\":\"\"|\"detail\":null",
      "\"detail\":\"\"|\"detail\":12",
      "\"reliability\":\"A\"|\"reliability\":null",
      "\"bugs\":0|\"bugs\":null",
      "\"duplication\":1.5|\"duplication\":null",
      "\"actual\":96.8|\"actual\":\"96.8\"",
      "\"actual\":96.8|\"actual\":-1",
      "\"actual\":96.8|\"actual\":101",
      "\"actual\":96.8|\"actual\":1e999",
      "\"duplication\":1.5|\"duplication\":150",
      "\"bugs\":0|\"bugs\":-1",
      "\"bugs\":0|\"bugs\":99999999999",
      "\"java\":15939|\"java\":-1",
      "\"reliability\":\"A\"|\"reliability\":\"Z\""})
  void refusesAReportChangedByHand(String original, String changed) {
    Judgement judgement = new Judgement(List.of(coverage("global", CheckStatus.PASSED, OptionalDouble.of(96.8))));
    String report = compact(written(judgement, measures(Optional.of(96.8))));

    assertThat(read(Verdict.PUBLISHABLE, report)).isPresent();
    assertThat(report).contains(original);
    assertThat(read(Verdict.PUBLISHABLE, report.replace(original, changed))).isEmpty();
  }

  @Test
  void refusesListsOfAnotherShape() {
    String start = "{\"format\":2,\"checks\":";

    assertThat(read(Verdict.UNCERTAIN, start + "{},\"global\":{}}")).isEmpty();
    assertThat(read(Verdict.UNCERTAIN, start + "[],\"global\":" + "{\"coverage\":null,\"duplication\":0,"
        + "\"linesOfCode\":0,\"bugs\":0,\"vulnerabilities\":0,\"hotspotsToReview\":0,\"reliability\":\"A\","
        + "\"security\":\"A\",\"maintainability\":\"A\",\"linesByLanguage\":[]}}")).isEmpty();
  }

  /** Le rapport se contredit : la file dit refusé, ses contrôles disent publiable. */
  @Test
  void refusesAReportThatContradictsTheQueue() {
    Judgement judgement = new Judgement(List.of(coverage("global", CheckStatus.PASSED, OptionalDouble.of(96.8))));
    String report = compact(written(judgement, measures(Optional.of(96.8))));

    assertThat(read(Verdict.REJECTED, report)).isEmpty();
    assertThat(read(Verdict.REJECTED, report.replace("\"PUBLISHABLE\"", "\"REJECTED\""))).isEmpty();
  }

  private static Optional<VerdictReport> read(Verdict verdict, String report) {
    return VerdictReport.read(REPOSITORY, new RequestState.Judged(Instant.EPOCH, COMMIT, verdict, report),
        JsonMapper.builder().build());
  }

  private static String written(Judgement judgement, QualityMeasures measures) {
    return new VerdictJson().render(REPOSITORY.toString(), COMMIT.value(), judgement, measures);
  }

  private static String compact(String report) {
    return JsonMapper.builder().build().readTree(report).toString();
  }

  private static CheckResult coverage(String scope, CheckStatus status, OptionalDouble actual) {
    return new CheckResult(scope, "coverage", status, actual, OptionalDouble.of(80), "");
  }

  private static CheckResult check(String scope, String name, CheckStatus status, String detail) {
    return new CheckResult(scope, name, status, OptionalDouble.empty(), OptionalDouble.empty(), detail);
  }

  private static QualityMeasures measures(Optional<Double> coverage) {
    Map<String, Integer> languages = new LinkedHashMap<>();
    languages.put("java", 15939);
    languages.put("ts", 2500);
    languages.put("xml", 43);
    return new QualityMeasures(coverage, 1.5, 18482, 0, 2, 3, Rating.A, Rating.B, Rating.C, languages);
  }
}
