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
package com.kycox.gqs.adapters.sonar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.CoverageCounts;
import com.kycox.gqs.core.GateStatus;
import com.kycox.gqs.core.QualityMeasures;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.Rating;
import com.kycox.gqs.core.RepositoryAnalysisException;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Le client est essayé contre un faux serveur Sonar qui répond ce qu'on lui prépare. */
class SonarClientTest {

  private static final String SECRET = "squ_tres_secret";
  private static final String KEY = "gqs:auteur:depot";

  private FakeSonarServer sonar;
  private SonarClient client;

  @BeforeEach
  void startFakeSonar() throws IOException {
    sonar = new FakeSonarServer();
    client = clientTo(sonar.port());
  }

  @AfterEach
  void stopFakeSonar() {
    sonar.stop();
  }

  private static SonarClient clientTo(int port) {
    return new SonarClient(URI.create("http://127.0.0.1:" + port), new SonarToken(SECRET), Duration.ofMillis(10));
  }

  private void answer(String path, String... bodies) {
    sonar.answer(path, bodies);
  }

  @Test
  void acceptsAServerThatIsUpWithAValidToken() {
    answer("/api/system/status", "200 {\"status\":\"UP\"}");
    answer("/api/authentication/validate", "200 {\"valid\":true}");

    client.checkReady();

    String expected = "Basic " + Base64.getEncoder().encodeToString((SECRET + ":").getBytes(StandardCharsets.UTF_8));
    assertThat(sonar.authorizations()).containsOnly(expected);
  }

  @Test
  void refusesAServerThatStillStarts() {
    answer("/api/system/status", "200 {\"status\":\"STARTING\"}");

    assertThatThrownBy(client::checkReady).isInstanceOf(AnalysisException.class).hasMessageContaining("STARTING");
  }

  @Test
  void refusesAnInvalidToken() {
    answer("/api/system/status", "200 {\"status\":\"UP\"}");
    answer("/api/authentication/validate", "200 {\"valid\":false}");

    assertThatThrownBy(client::checkReady).isInstanceOf(AnalysisException.class).hasMessageContaining("Jeton Sonar refusé");
  }

  @Test
  void explainsARefusedTokenWithoutWritingIt() {
    answer("/api/system/status", "401 ");

    assertThatThrownBy(client::checkReady).isInstanceOf(AnalysisException.class)
        .hasMessageContaining("GQS_SONAR_TOKEN").hasMessageNotContaining(SECRET);
  }

  @Test
  void explainsAnUnexpectedCode() {
    answer("/api/system/status", "500 oups");

    assertThatThrownBy(client::checkReady).isInstanceOf(AnalysisException.class).hasMessageContaining("500");
  }

  @Test
  void explainsAServerThatIsStopped() {
    int port = sonar.port();
    sonar.stop();

    assertThatThrownBy(clientTo(port)::checkReady).isInstanceOf(AnalysisException.class)
        .hasMessageContaining("injoignable").hasMessageNotContaining(SECRET);
  }

  @Test
  void refusesAnUnreadableAnswer() {
    answer("/api/system/status", "200 pas du json");

    assertThatThrownBy(client::checkReady).isInstanceOf(AnalysisException.class).hasMessageContaining("illisible");
  }

  @Test
  void refusesAnEnormousAnswer() {
    answer("/api/system/status", "200 " + "x".repeat(5 * 1024 * 1024));

    assertThatThrownBy(client::checkReady).isInstanceOf(AnalysisException.class).hasMessageContaining("trop grande");
  }

  private static String task(String id, String status) {
    return "{\"queue\":[],\"current\":{\"id\":\"" + id + "\",\"status\":\"" + status + "\"}}";
  }

  @Test
  void waitsForTheCalculationOfTheNewAnalysis() {
    answer("/api/ce/component",
        "404 ",
        "200 " + task("ancienne", "SUCCESS"),
        "200 {\"queue\":[{\"status\":\"IN_PROGRESS\"}],\"current\":{\"id\":\"ancienne\",\"status\":\"SUCCESS\"}}",
        "200 " + task("nouvelle", "SUCCESS"));

    assertThatCode(() -> client.awaitAnalysis(KEY, "ancienne", Duration.ofSeconds(10))).doesNotThrowAnyException();
  }

  @Test
  void knowsTheLatestCalculationOfAProject() {
    answer("/api/ce/component", "200 " + task("t1", "SUCCESS"));
    assertThat(client.latestTask(KEY)).isEqualTo("t1");

    answer("/api/ce/component", "404 ");
    assertThat(client.latestTask(KEY)).isEmpty();
  }

  @Test
  void doesNotBlameTheRepositoryForACancelledCalculation() {
    answer("/api/ce/component", "200 " + task("nouvelle", "CANCELED"));

    assertThatThrownBy(() -> client.awaitAnalysis(KEY, "ancienne", Duration.ofSeconds(10)))
        .isExactlyInstanceOf(AnalysisException.class).hasMessageContaining("CANCELED");
  }

  @Test
  void failsWhenTheCalculationFails() {
    answer("/api/ce/component", "200 " + task("nouvelle", "FAILED"));

    assertThatThrownBy(() -> client.awaitAnalysis(KEY, "ancienne", Duration.ofSeconds(10)))
        .isInstanceOf(RepositoryAnalysisException.class).hasMessageContaining("FAILED");
  }

  @Test
  void givesUpWhenNoNewCalculationAppears() {
    answer("/api/ce/component", "200 " + task("ancienne", "SUCCESS"));

    assertThatThrownBy(() -> client.awaitAnalysis(KEY, "ancienne", Duration.ofMillis(100)))
        .isInstanceOf(AnalysisException.class).hasMessageContaining("pas fini");
  }

  @Test
  void refusesAnUnknownPage() {
    answer("/api/system/status", "404 ");

    assertThatThrownBy(client::checkReady).isInstanceOf(AnalysisException.class).hasMessageContaining("/api/system/status");
  }

  private void answerMetrics(String... keys) {
    StringBuilder metrics = new StringBuilder("{\"metrics\":[");
    for (int i = 0; i < keys.length; i++) {
      metrics.append(i == 0 ? "" : ",").append("{\"key\":\"").append(keys[i]).append("\"}");
    }
    answer("/api/metrics/search", "200 " + metrics + "]}");
  }

  @Test
  void readsTheGateTheConditionsAndTheMeasures() {
    answer("/api/qualitygates/project_status", "200 {\"projectStatus\":{\"status\":\"ERROR\",\"conditions\":["
        + "{\"status\":\"OK\",\"metricKey\":\"coverage\",\"errorThreshold\":\"70\",\"actualValue\":\"97.3\"},"
        + "{\"status\":\"ERROR\",\"metricKey\":\"software_quality_security_rating\",\"errorThreshold\":\"1\","
        + "\"actualValue\":\"4\"}]}}");
    answerMetrics("coverage", "duplicated_lines_density", "ncloc", "bugs", "vulnerabilities", "security_hotspots",
        "software_quality_reliability_rating", "software_quality_security_rating",
        "software_quality_maintainability_rating", "ncloc_language_distribution", "autre");
    answer("/api/measures/component", "200 {\"component\":{\"measures\":["
        + "{\"metric\":\"ncloc_language_distribution\",\"value\":\"ts=2100;java=15354;css=11\"},"
        + "{\"metric\":\"coverage\",\"value\":\"97.3\"},{\"metric\":\"duplicated_lines_density\",\"value\":\"0.5\"},"
        + "{\"metric\":\"ncloc\",\"value\":\"17465\"},{\"metric\":\"bugs\",\"value\":\"2\"},"
        + "{\"metric\":\"vulnerabilities\",\"value\":\"1\"},{\"metric\":\"security_hotspots\",\"value\":\"3\"},"
        + "{\"metric\":\"software_quality_reliability_rating\",\"value\":\"1.0\"},"
        + "{\"metric\":\"software_quality_security_rating\",\"value\":\"4.0\"},"
        + "{\"metric\":\"software_quality_maintainability_rating\",\"value\":\"2.0\"}]}}");

    QualityReport report = client.report(KEY);

    assertThat(report.gate()).isEqualTo(GateStatus.FAILED);
    assertThat(report.conditions()).hasSize(2);
    assertThat(report.conditions().get(0).met()).isTrue();
    assertThat(report.conditions().get(1).met()).isFalse();
    assertThat(report.conditions().get(1).actual()).isEqualTo("4");
    assertThat(report.measures().coverage()).contains(97.3);
    assertThat(report.measures().duplication()).isEqualTo(0.5);
    assertThat(report.measures().linesOfCode()).isEqualTo(17465);
    assertThat(report.measures().bugs()).isEqualTo(2);
    assertThat(report.measures().vulnerabilities()).isEqualTo(1);
    assertThat(report.measures().hotspotsToReview()).isEqualTo(3);
    assertThat(report.measures().reliability()).isEqualTo(Rating.A);
    assertThat(report.measures().security()).isEqualTo(Rating.D);
    assertThat(report.measures().maintainability()).isEqualTo(Rating.B);
    assertThat(report.measures().linesByLanguage()).containsExactly(
        entry("java", 15354), entry("ts", 2100), entry("css", 11));
    assertThat(report.dashboard()).isEqualTo(
        "http://127.0.0.1:" + sonar.port() + "/dashboard?id=gqs%3Aauteur%3Adepot");
  }

  @Test
  void aMissingCoverageStaysMissingAndMissingRatingsAreTheWorst() {
    answer("/api/qualitygates/project_status", "200 {\"projectStatus\":{\"status\":\"OK\",\"conditions\":[]}}");
    answerMetrics("coverage", "ncloc", "reliability_rating");
    answer("/api/measures/component", "200 {\"component\":{\"measures\":["
        + "{\"metric\":\"ncloc\",\"value\":\"10\"},{\"metric\":\"reliability_rating\",\"value\":\"1.0\"}]}}");

    QualityReport report = client.report(KEY);

    assertThat(report.gate()).isEqualTo(GateStatus.PASSED);
    assertThat(report.measures().coverage()).isEmpty();
    assertThat(report.measures().reliability()).isEqualTo(Rating.A);
    assertThat(report.measures().security()).isEqualTo(Rating.E);
  }

  @Test
  void ignoresALanguageDistributionItCannotRead() {
    answer("/api/qualitygates/project_status", "200 {\"projectStatus\":{\"status\":\"OK\"}}");
    answerMetrics("ncloc_language_distribution");
    answer("/api/measures/component", "200 {\"component\":{\"measures\":["
        + "{\"metric\":\"ncloc_language_distribution\",\"value\":\"java=12;=3;ts=abc;x=1=2;;kt=7\"}]}}");

    assertThat(client.report(KEY).measures().linesByLanguage()).containsOnlyKeys("java", "kt");
  }

  @Test
  void worksWithoutAnyKnownMetric() {
    answer("/api/qualitygates/project_status", "200 {\"projectStatus\":{\"status\":\"OK\"}}");
    answerMetrics("autre");

    assertThat(client.report(KEY).measures().coverage()).isEmpty();
  }

  @Test
  void refusesAProjectWithoutGate() {
    answer("/api/qualitygates/project_status", "200 {\"projectStatus\":{\"status\":\"NONE\"}}");

    assertThatThrownBy(() -> client.report(KEY))
        .isExactlyInstanceOf(AnalysisException.class).hasMessageContaining("NONE");
  }

  @Test
  void refusesAMeasureThatIsNotANumber() {
    answer("/api/qualitygates/project_status", "200 {\"projectStatus\":{\"status\":\"OK\"}}");
    answerMetrics("coverage");
    answer("/api/measures/component", "200 {\"component\":{\"measures\":[{\"metric\":\"coverage\",\"value\":\"beaucoup\"}]}}");

    assertThatThrownBy(() -> client.report(KEY))
        .isInstanceOf(RepositoryAnalysisException.class).hasMessageContaining("inattendues");
  }

  private static String file(String language, int toCover, int uncovered, int conditions, int uncoveredConditions) {
    return "{\"language\":\"" + language + "\",\"measures\":["
        + "{\"metric\":\"lines_to_cover\",\"value\":\"" + toCover + "\"},"
        + "{\"metric\":\"uncovered_lines\",\"value\":\"" + uncovered + "\"},"
        + "{\"metric\":\"conditions_to_cover\",\"value\":\"" + conditions + "\"},"
        + "{\"metric\":\"uncovered_conditions\",\"value\":\"" + uncoveredConditions + "\"}]}";
  }

  private static String page(int total, String... files) {
    return "200 {\"paging\":{\"total\":" + total + "},\"components\":[" + String.join(",", files) + "]}";
  }

  private QualityMeasures measuresWithFiles(String... pages) {
    answer("/api/qualitygates/project_status", "200 {\"projectStatus\":{\"status\":\"OK\"}}");
    answerMetrics("ncloc");
    answer("/api/measures/component", "200 {\"component\":{\"measures\":[]}}");
    answer("/api/measures/component_tree", pages);
    return client.report(KEY).measures();
  }

  @Test
  void addsUpTheCoverageOfEachLanguageFileByFile() {
    QualityMeasures measures = measuresWithFiles(page(4,
        file("java", 10, 2, 4, 1), file("java", 20, 0, 0, 0), file("ts", 5, 5, 0, 0),
        "{\"language\":\"java\",\"measures\":[{\"metric\":\"ncloc\",\"value\":\"9\"}]}"));

    assertThat(measures.coverageByLanguage()).containsOnlyKeys("java", "ts");
    assertThat(measures.coverageByLanguage().get("java")).isEqualTo(new CoverageCounts(34, 3));
    assertThat(measures.coverageByLanguage().get("ts")).isEqualTo(new CoverageCounts(5, 5));
  }

  @Test
  void readsEveryPageOfFiles() {
    QualityMeasures measures = measuresWithFiles(page(3, file("java", 10, 1, 0, 0), file("java", 10, 1, 0, 0)),
        page(3, file("java", 10, 1, 0, 0)));

    assertThat(measures.coverageByLanguage().get("java")).isEqualTo(new CoverageCounts(30, 3));
  }

  @Test
  void doesNotJudgeASumThatStopsBeforeTheTotal() {
    QualityMeasures measures = measuresWithFiles(page(9, file("java", 10, 1, 0, 0)), page(9));

    assertThat(measures.coverageByLanguage()).isEmpty();
  }

  @Test
  void ignoresFilesWithAStrangeLanguage() {
    QualityMeasures measures = measuresWithFiles(page(3, file("Java Script!", 10, 1, 0, 0), file("", 10, 1, 0, 0),
        file("kt", 10, 1, 0, 0)));

    assertThat(measures.coverageByLanguage()).containsOnlyKeys("kt");
  }

  @Test
  void hasNoCoverageByLanguageWhenSonarDoesNotAnswer() {
    answer("/api/qualitygates/project_status", "200 {\"projectStatus\":{\"status\":\"OK\"}}");
    answerMetrics("ncloc");
    answer("/api/measures/component", "200 {\"component\":{\"measures\":[]}}");

    assertThat(client.report(KEY).measures().coverageByLanguage()).isEmpty();
  }

  @Test
  void doesNotGuessWhenThereAreTooManyFiles() {
    QualityMeasures measures = measuresWithFiles(page(1_000_000, file("java", 10, 1, 0, 0)));

    assertThat(measures.coverageByLanguage()).isEmpty();
  }

  @Test
  void refusesCountsThatAreNotWholeNumbers() {
    answer("/api/qualitygates/project_status", "200 {\"projectStatus\":{\"status\":\"OK\"}}");
    answerMetrics("ncloc");
    answer("/api/measures/component", "200 {\"component\":{\"measures\":[]}}");
    answer("/api/measures/component_tree", page(1, file("java", 10, 1, 0, 0).replace("\"10\"", "\"dix\"")));

    assertThatThrownBy(() -> client.report(KEY))
        .isInstanceOf(RepositoryAnalysisException.class).hasMessageContaining("inattendues");
  }

  @Test
  void refusesMoreUncoveredThanToCover() {
    answer("/api/qualitygates/project_status", "200 {\"projectStatus\":{\"status\":\"OK\"}}");
    answerMetrics("ncloc");
    answer("/api/measures/component", "200 {\"component\":{\"measures\":[]}}");
    answer("/api/measures/component_tree", page(1, file("java", 10, 11, 0, 0)));

    assertThatThrownBy(() -> client.report(KEY))
        .isInstanceOf(RepositoryAnalysisException.class).hasMessageContaining("inattendues");
  }

  @Test
  void blamesTheRepositoryForAnImpossibleCoverageAndSaysWhich() {
    answer("/api/qualitygates/project_status", "200 {\"projectStatus\":{\"status\":\"OK\"}}");
    answerMetrics("coverage");
    answer("/api/measures/component",
        "200 {\"component\":{\"measures\":[{\"metric\":\"coverage\",\"value\":\"120.0\"}]}}");

    assertThatThrownBy(() -> client.report(KEY))
        .isInstanceOf(RepositoryAnalysisException.class).hasMessageContaining("120.0");
  }

  @Test
  void blamesTheRepositoryWhenTheListOfItsFilesIsTooLong() {
    assertThatThrownBy(() -> measuresWithFiles("200 " + "x".repeat(5 * 1024 * 1024)))
        .isInstanceOf(RepositoryAnalysisException.class).hasMessageContaining("trop longues");
  }

  @Test
  void blamesSonarWhenItsListOfMetricsIsTooLong() {
    answer("/api/qualitygates/project_status", "200 {\"projectStatus\":{\"status\":\"OK\"}}");
    answer("/api/metrics/search", "200 " + "x".repeat(5 * 1024 * 1024));

    assertThatThrownBy(() -> client.report(KEY))
        .isInstanceOf(AnalysisException.class).isNotInstanceOf(RepositoryAnalysisException.class);
  }

  @Test
  void blamesSonarForAnUnreadableAnswerAboutAProject() {
    assertThatThrownBy(() -> measuresWithFiles("200 pas du json")).isExactlyInstanceOf(AnalysisException.class);
  }
}
