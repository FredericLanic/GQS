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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.GateStatus;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.Rating;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Le client est essayé contre un faux serveur Sonar qui répond ce qu'on lui prépare. */
class SonarClientTest {

  private static final String SECRET = "squ_tres_secret";
  private static final String KEY = "gqs:auteur:depot";
  private static final DateTimeFormatter SONAR_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxx");

  private HttpServer server;
  private SonarClient client;
  private final Map<String, Deque<String>> answers = new HashMap<>();
  private final List<String> authorizations = new ArrayList<>();

  @BeforeEach
  void startFakeSonar() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", exchange -> {
      authorizations.add(exchange.getRequestHeaders().getFirst("Authorization"));
      Deque<String> queue = answers.get(exchange.getRequestURI().getPath());
      String answer = queue == null ? "404 " : queue.size() > 1 ? queue.poll() : queue.peek();
      int code = Integer.parseInt(answer.substring(0, 3));
      byte[] body = answer.substring(4).getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(code, body.length == 0 ? -1 : body.length);
      if (body.length > 0) {
        exchange.getResponseBody().write(body);
      }
      exchange.close();
    });
    server.start();
    client = clientTo(server.getAddress().getPort());
  }

  @AfterEach
  void stopFakeSonar() {
    server.stop(0);
  }

  private static SonarClient clientTo(int port) {
    return new SonarClient(URI.create("http://127.0.0.1:" + port), new SonarToken(SECRET), Duration.ofMillis(10));
  }

  private void answer(String path, String... bodies) {
    answers.put(path, new ArrayDeque<>(List.of(bodies)));
  }

  @Test
  void acceptsAServerThatIsUpWithAValidToken() {
    answer("/api/system/status", "200 {\"status\":\"UP\"}");
    answer("/api/authentication/validate", "200 {\"valid\":true}");

    client.checkReady();

    String expected = "Basic " + Base64.getEncoder().encodeToString((SECRET + ":").getBytes(StandardCharsets.UTF_8));
    assertThat(authorizations).containsOnly(expected);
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
    int port = server.getAddress().getPort();
    server.stop(0);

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

  private static String task(String submitted, String status) {
    return "{\"queue\":[],\"current\":{\"status\":\"" + status + "\",\"submittedAt\":\"" + submitted + "\"}}";
  }

  private static String sonarTime(Instant instant) {
    return SONAR_TIME.format(OffsetDateTime.ofInstant(instant, ZoneOffset.UTC));
  }

  @Test
  void waitsForTheCalculationOfTheNewAnalysis() {
    Instant start = Instant.now().minusSeconds(5);
    String old = sonarTime(start.minusSeconds(3600));
    String fresh = sonarTime(start.plusSeconds(2));
    answer("/api/ce/component",
        "200 " + task(old, "SUCCESS"),
        "200 {\"queue\":[{\"status\":\"IN_PROGRESS\"}],\"current\":{\"status\":\"SUCCESS\",\"submittedAt\":\"" + old + "\"}}",
        "200 " + task(fresh, "SUCCESS"));

    client.awaitAnalysis(KEY, start, Duration.ofSeconds(10));
  }

  @Test
  void failsWhenTheCalculationFails() {
    Instant start = Instant.now().minusSeconds(5);
    answer("/api/ce/component", "200 " + task(sonarTime(start.plusSeconds(1)), "FAILED"));

    assertThatThrownBy(() -> client.awaitAnalysis(KEY, start, Duration.ofSeconds(10)))
        .isInstanceOf(AnalysisException.class).hasMessageContaining("FAILED");
  }

  @Test
  void givesUpWhenTheCalculationIsTooLong() {
    Instant start = Instant.now();
    answer("/api/ce/component", "200 " + task(sonarTime(start.minusSeconds(3600)), "SUCCESS"));

    assertThatThrownBy(() -> client.awaitAnalysis(KEY, start, Duration.ofMillis(100)))
        .isInstanceOf(AnalysisException.class).hasMessageContaining("pas fini");
  }

  @Test
  void refusesAnUnexpectedDate() {
    answer("/api/ce/component", "200 " + task("hier", "SUCCESS"));

    assertThatThrownBy(() -> client.awaitAnalysis(KEY, Instant.now(), Duration.ofSeconds(1)))
        .isInstanceOf(AnalysisException.class).hasMessageContaining("Date");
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
        "software_quality_maintainability_rating", "autre");
    answer("/api/measures/component", "200 {\"component\":{\"measures\":["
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
    assertThat(report.dashboard()).isEqualTo(
        "http://127.0.0.1:" + server.getAddress().getPort() + "/dashboard?id=gqs%3Aauteur%3Adepot");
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
  void worksWithoutAnyKnownMetric() {
    answer("/api/qualitygates/project_status", "200 {\"projectStatus\":{\"status\":\"OK\"}}");
    answerMetrics("autre");

    assertThat(client.report(KEY).measures().coverage()).isEmpty();
  }

  @Test
  void refusesAProjectWithoutGate() {
    answer("/api/qualitygates/project_status", "200 {\"projectStatus\":{\"status\":\"NONE\"}}");

    assertThatThrownBy(() -> client.report(KEY)).isInstanceOf(AnalysisException.class).hasMessageContaining("NONE");
  }

  @Test
  void refusesAMeasureThatIsNotANumber() {
    answer("/api/qualitygates/project_status", "200 {\"projectStatus\":{\"status\":\"OK\"}}");
    answerMetrics("coverage");
    answer("/api/measures/component", "200 {\"component\":{\"measures\":[{\"metric\":\"coverage\",\"value\":\"beaucoup\"}]}}");

    assertThatThrownBy(() -> client.report(KEY)).isInstanceOf(AnalysisException.class).hasMessageContaining("inattendues");
  }
}
