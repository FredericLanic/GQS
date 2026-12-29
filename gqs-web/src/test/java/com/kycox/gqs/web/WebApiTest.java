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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import com.kycox.gqs.adapters.home.ApiToken;
import com.kycox.gqs.adapters.queue.PostgresProjectQueue;
import com.kycox.gqs.adapters.queue.TestDatabase;
import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.Verdict;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Base64;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * La vraie API, sur un port libre et avec sa propre file. Les requêtes sont écrites à la main : les en-têtes {@code Host}
 * et {@code Origin} doivent pouvoir être faux.
 */
class WebApiTest {

  private static final String SUBMISSION = "{\"url\":\"https://github.com/owner/repo\",\"ref\":\"main\"}";
  private static final CommitSha COMMIT = new CommitSha("b9f40e4b637c21843db7714c10d32a7980e495c2");

  private final JsonMapper mapper = JsonMapper.builder().build();
  private final ListAppender<ILoggingEvent> log = new ListAppender<>();
  private String userHome;
  private TestDatabase database;
  private Path home;
  private ConfigurableApplicationContext application;
  private int port;

  private record Reply(int status, String headers, String body) {
  }

  @BeforeEach
  void startsTheApi() throws IOException {
    userHome = System.getProperty("user.home");
    // Sous target, et non un dossier temporaire du système : « mvn clean » l'efface.
    home = Files.createTempDirectory(Path.of("target").toAbsolutePath(), "home");
    System.setProperty("user.home", home.toString());
    database = TestDatabase.emptied();
    database.writePassword(passwordFile());
    System.setProperty("gqs.db.port", Integer.toString(database.port()));
    System.setProperty("gqs.db.name", database.name());
    application = GqsWebApplication.start("--server.port=0");
    port = ((WebServerApplicationContext) application).getWebServer().getPort();
    recordsTheLog();
  }

  @AfterEach
  void stopsTheApi() {
    ((Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)).detachAppender(log);
    if (application != null) {
      application.close();
    }
    System.setProperty("user.home", userHome);
    System.clearProperty("gqs.db.port");
    System.clearProperty("gqs.db.name");
  }

  @Test
  void addsARepositoryOnceAndShowsIt() throws IOException {
    Reply added = post(SUBMISSION);
    Reply again = post(SUBMISSION);

    assertThat(added.status()).isEqualTo(201);
    assertThat(added.headers()).contains("Location: /api/analyses/1");
    assertThat(again.status()).isEqualTo(200);
    JsonNode view = mapper.readTree(get("/api/analyses/1").body());
    assertThat(mapper.readTree(again.body())).isEqualTo(view);
    assertThat(view.path("repository").stringValue()).isEqualTo("owner/repo");
    assertThat(view.path("ref").stringValue()).isEqualTo("main");
    assertThat(view.path("status").stringValue()).isEqualTo("WAITING");
    assertThat(view.path("addedAt").stringValue()).endsWith("Z");
    assertThat(view.path("startedAt").isNull()).isTrue();
    assertThat(view.path("finishedAt").isNull()).isTrue();
  }

  @ParameterizedTest
  @ValueSource(strings = {"{\"url\":\"https://github.com/owner/repo\"}",
      "{\"url\":\"https://github.com/owner/repo\",\"ref\":null}"})
  void analysesTheDefaultBranchWithoutARef(String submission) throws IOException {
    assertThat(mapper.readTree(post(submission).body()).path("ref").stringValue()).isEqualTo("HEAD");
  }

  @Test
  void saysARequestIsRunningOnceItIsTaken() throws IOException {
    add();
    queue().takeNext();

    JsonNode view = mapper.readTree(get("/api/analyses/1").body());

    assertThat(view.path("status").stringValue()).isEqualTo("RUNNING");
    assertThat(view.path("startedAt").stringValue()).endsWith("Z");
    assertThat(view.path("finishedAt").isNull()).isTrue();
  }

  @Test
  void showsTheReportOfAJudgedRequest() throws IOException {
    add();
    queue().recordVerdict(1, COMMIT, Verdict.REJECTED, "{\"verdict\":\"REJECTED\"}");

    JsonNode view = mapper.readTree(get("/api/analyses/1").body());

    assertThat(view.path("status").stringValue()).isEqualTo("DONE");
    assertThat(view.path("report").path("verdict").stringValue()).isEqualTo("REJECTED");
  }

  @Test
  void showsOnlyTheFirstLineOfAFailure() throws IOException {
    add();
    queue().recordFailure(1, "Dépôt introuvable\nC:\\Users\\secret");

    JsonNode view = mapper.readTree(get("/api/analyses/1").body());

    assertThat(view.path("status").stringValue()).isEqualTo("FAILED");
    assertThat(view.path("failure").stringValue()).isEqualTo("Dépôt introuvable");
  }

  @ParameterizedTest
  @ValueSource(strings = {"pas du JSON", "[1]"})
  void doesNotReturnAReportThatIsNotAJsonObject(String report) throws IOException {
    add();
    queue().recordVerdict(1, COMMIT, Verdict.REJECTED, report);

    assertError(get("/api/analyses/1"), 500, "REQUEST_UNREADABLE");
  }

  @Test
  void reportsARequestModifiedOutsideGqs() throws IOException, SQLException {
    add();
    try (Connection connection = database.connect();
        Statement statement = connection.createStatement()) {
      statement.execute("UPDATE queued_project SET added_at = 'hier'");
    }

    assertError(get("/api/analyses/1"), 500, "REQUEST_UNREADABLE");
  }

  @Test
  void listsNothingInAnEmptyQueue() throws IOException {
    Reply reply = get("/api/analyses");

    assertThat(reply.status()).isEqualTo(200);
    assertThat(mapper.readTree(reply.body()).path("total").longValue()).isZero();
    assertThat(mapper.readTree(reply.body()).path("analyses").isEmpty()).isTrue();
  }

  @Test
  void listsEveryStateLatestFirstWithoutTheReports() throws IOException {
    for (String ref : new String[] {"done", "failed", "running", "waiting"}) {
      queue().add(new RepositoryUrl("owner", "repo"), new GitRef(ref));
    }
    // Un rapport abîmé ne gêne pas la liste : elle ne l'analyse pas.
    queue().recordVerdict(1, COMMIT, Verdict.REJECTED, "pas du JSON");
    queue().recordFailure(2, "Dépôt introuvable\nC:\\Users\\secret");
    queue().takeNext();

    JsonNode list = mapper.readTree(get("/api/analyses").body()).path("analyses");

    assertThat(list.valueStream().map(analysis -> analysis.path("status").stringValue()))
        .containsExactly("WAITING", "RUNNING", "FAILED", "DONE");
    assertThat(list.path(1).path("startedAt").stringValue()).endsWith("Z");
    assertThat(list.path(2).path("failure").stringValue()).isEqualTo("Dépôt introuvable");
    assertThat(list.path(3).path("verdict").stringValue()).isEqualTo("REJECTED");
    assertThat(list.path(3).has("report")).isFalse();
  }

  @Test
  void listsTwentyRequestsPerPageByDefault() throws IOException {
    addFailed(21);

    JsonNode first = mapper.readTree(get("/api/analyses").body());
    JsonNode second = mapper.readTree(get("/api/analyses?page=2").body());

    assertThat(first.path("page").intValue()).isEqualTo(1);
    assertThat(first.path("size").intValue()).isEqualTo(20);
    assertThat(first.path("total").longValue()).isEqualTo(21);
    assertThat(first.path("analyses").size()).isEqualTo(20);
    assertThat(second.path("analyses").size()).isEqualTo(1);
    assertThat(second.path("analyses").path(0).path("id").longValue()).isEqualTo(1);
  }

  @Test
  void acceptsThePageSizeUpToOneHundred() throws IOException {
    addFailed(3);

    JsonNode page = mapper.readTree(get("/api/analyses?page=2&size=2").body());

    assertThat(page.path("analyses").path(0).path("id").longValue()).isEqualTo(1);
    assertThat(get("/api/analyses?size=100").status()).isEqualTo(200);
    assertThat(get("/api/analyses?page=2147483647&size=100").status()).isEqualTo(200);
  }

  @Test
  void refusesAPageThatIsBadlyEncoded() throws IOException {
    assertError(get("/api/analyses?page=%zz"), 400, "BAD_REQUEST");
  }

  @Test
  void refusesAPageOutOfBounds() throws IOException {
    for (String query : new String[] {"page=0", "page=-1", "page=abc", "page=2147483648", "size=0", "size=101"}) {
      assertError(get("/api/analyses?" + query), 400, "INVALID_PAGE");
    }
  }

  private void addFailed(int count) {
    for (int i = 1; i <= count; i++) {
      queue().add(new RepositoryUrl("owner", "repo"), new GitRef("branche" + i));
      queue().recordFailure(i, "Dépôt introuvable");
    }
  }

  @Test
  void listsAnUnreadableRequestByItsNumberSoThatItCanBeRemoved() throws IOException, SQLException {
    add();
    try (Connection connection = database.connect();
        Statement statement = connection.createStatement()) {
      statement.execute("UPDATE queued_project SET added_at = 'hier'");
    }

    JsonNode listed = mapper.readTree(get("/api/analyses").body()).path("analyses").path(0);

    assertThat(listed.path("status").stringValue()).isEqualTo("UNREADABLE");
    assertThat(listed.path("repository").isNull()).isTrue();
    assertThat(delete("/api/analyses/" + listed.path("id").longValue()).status()).isEqualTo(204);
  }

  @Test
  void removesAWaitingRequest() throws IOException {
    add();

    Reply removed = delete("/api/analyses/1");

    assertThat(removed.status()).isEqualTo(204);
    assertThat(removed.body()).isEmpty();
    assertError(get("/api/analyses/1"), 404, "NOT_FOUND");
  }

  @Test
  void removesAWaitingRequestThatCanNoLongerBeRead() throws IOException, SQLException {
    add();
    try (Connection connection = database.connect();
        Statement statement = connection.createStatement()) {
      statement.execute("UPDATE queued_project SET added_at = 'hier'");
    }

    assertThat(delete("/api/analyses/1").status()).isEqualTo(204);
  }

  @Test
  void keepsARequestThatIsRunning() throws IOException {
    add();
    queue().takeNext();

    assertError(delete("/api/analyses/1"), 409, "NOT_WAITING");
    assertThat(get("/api/analyses/1").status()).isEqualTo(200);
  }

  @Test
  void keepsARequestThatIsFinished() throws IOException {
    add();
    queue().recordFailure(1, "Dépôt introuvable");

    assertError(delete("/api/analyses/1"), 409, "NOT_WAITING");
    assertThat(get("/api/analyses/1").status()).isEqualTo(200);
  }

  @ParameterizedTest
  @ValueSource(strings = {"/api/analyses/42", "/api/analyses/un"})
  void removesNothingForAnUnknownNumber(String path) throws IOException {
    assertError(delete(path), 404, "NOT_FOUND");
  }

  @Test
  void removesNothingForAnotherSite() throws IOException {
    add();

    assertError(send("DELETE /api/analyses/1", host(), "Origin: https://evil.example\r\n", ""), 403, "FORBIDDEN_ORIGIN");
    assertThat(get("/api/analyses/1").status()).isEqualTo(200);
  }

  @ParameterizedTest
  @ValueSource(strings = {"/api/analyses/42", "/api/analyses/un", "/api/analyses/99999999999999999999", "/autre"})
  void findsNothingElsewhere(String path) throws IOException {
    assertError(get(path), 404, "NOT_FOUND");
  }

  @Test
  void refusesAnAddressWithATokenWithoutRepeatingIt() throws IOException {
    Reply reply = post("{\"url\":\"https://ghp_SECRET@github.com/owner/repo\"}");

    assertError(reply, 400, "INVALID_URL");
    assertThat(reply.body()).doesNotContain("SECRET");
    assertNeverLogged("SECRET");
  }

  /** Un formulaire des pages : le message de GQS, puis celui de Tomcat, recopient la valeur reçue. */
  @ParameterizedTest
  @CsvSource({"url=https://ghp_SECRET@github.com/owner/repo", "url=https://ghp_SECRET@github.com/owner/repo%zz"})
  void neverLogsTheAddressRefusedInAForm(String form) throws IOException {
    String headers = "Content-Type: application/x-www-form-urlencoded\r\nOrigin: http://" + host() + "\r\n";

    Reply reply = send("POST /analyses", host(), headers, form);

    assertThat(reply.status()).isEqualTo(400);
    assertThat(reply.body()).doesNotContain("SECRET");
    assertNeverLogged("SECRET");
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {
      "{}|INVALID_URL",
      "{\"url\":12}|INVALID_URL",
      "{\"url\":\"https://github.com/owner/..\"}|INVALID_URL",
      "{\"url\":\"https://github.com/o/r\",\"ref\":\"-x\"}|INVALID_REF",
      "{\"url\":\"https://github.com/o/r\",\"ref\":12}|INVALID_REF",
      "pas du JSON|INVALID_BODY",
      "[1]|INVALID_BODY",
      "{\"url\":\"https://github.com/o/r\"} en trop|INVALID_BODY"})
  void refusesWhatItDoesNotUnderstand(String submission, String code) throws IOException {
    assertError(post(submission), 400, code);
  }

  @Test
  void refusesARefThatIsTooLong() throws IOException {
    String ref = "a".repeat(256);

    assertError(post("{\"url\":\"https://github.com/o/r\",\"ref\":\"" + ref + "\"}"), 400, "INVALID_REF");
  }

  @Test
  void countsTheBodyWhileReadingIt() throws IOException {
    String body = SUBMISSION + " ".repeat(4096);
    String chunked = Integer.toHexString(body.length()) + "\r\n" + body + "\r\n0\r\n\r\n";

    assertError(post(body), 413, "REQUEST_TOO_LARGE");
    assertError(send("POST /api/analyses", host(), "Content-Type: application/json\r\nTransfer-Encoding: chunked\r\n",
        chunked), 413, "REQUEST_TOO_LARGE");
    assertError(get("/api/analyses/1"), 404, "NOT_FOUND");
  }

  @Test
  void acceptsOnlyJsonAndItsOwnMethods() throws IOException {
    assertError(send("POST /api/analyses", host(), "Content-Type: text/plain\r\n", SUBMISSION), 415,
        "UNSUPPORTED_MEDIA_TYPE");
    assertError(send("PUT /api/analyses/1", host(), "", ""), 405, "METHOD_NOT_ALLOWED");
    assertError(send("DELETE /api/analyses", host(), "", ""), 405, "METHOD_NOT_ALLOWED");
    assertError(send("GET /api/analyses/1", host(), "Accept: text/html\r\n", ""), 404, "NOT_FOUND");
    add();
    assertError(send("GET /api/analyses/1", host(), "Accept: text/html\r\n", ""), 406, "NOT_ACCEPTABLE");
  }

  @ParameterizedTest
  @ValueSource(strings = {"evil.example", "evil.example:%d", "127.0.0.1", "127.0.0.1.evil.example:%d"})
  void refusesAnotherHostName(String host) throws IOException {
    assertError(send("GET /api/analyses/1", host.formatted(port), "", ""), 403, "FORBIDDEN_ORIGIN");
  }

  @ParameterizedTest
  @ValueSource(strings = {"https://evil.example", "null", "http://127.0.0.1:1"})
  void addsNothingForAnotherSite(String origin) throws IOException {
    String headers = "Content-Type: application/json\r\nOrigin: " + origin + "\r\n";

    assertError(send("POST /api/analyses", host(), headers, SUBMISSION), 403, "FORBIDDEN_ORIGIN");
    assertError(get("/api/analyses/1"), 404, "NOT_FOUND");
  }

  @Test
  void grantsNothingToAPreflight() throws IOException {
    Reply reply = send("OPTIONS /api/analyses", host(),
        "Origin: https://evil.example\r\nAccess-Control-Request-Method: POST\r\n", "");

    assertThat(reply.status()).isEqualTo(403);
    assertThat(reply.headers()).doesNotContainIgnoringCase("Access-Control");
  }

  @Test
  void acceptsItsOwnOriginAndLocalhost() throws IOException {
    String headers = "Content-Type: application/json\r\nOrigin: http://localhost:" + port + "\r\n";

    assertThat(send("POST /api/analyses", "localhost:" + port, headers, SUBMISSION).status()).isEqualTo(201);
  }

  @Test
  void refusesARepositoryWhenTheQueueIsFull() throws IOException {
    for (int i = 0; i < 100; i++) {
      queue().add(new RepositoryUrl("owner", "repo"), new GitRef("branche" + i));
    }

    assertError(post(SUBMISSION), 429, "QUEUE_FULL");
  }

  @Test
  void hidesThePathOfAQueueItCannotRead() throws IOException {
    Files.writeString(passwordFile(), "faux");

    Reply reply = get("/api/analyses/1");

    assertError(reply, 503, "QUEUE_UNAVAILABLE");
    assertThat(reply.body()).doesNotContain("jdbc", "home");
  }

  @Test
  void refusesToListenBeyondThisComputer() {
    assertThatThrownBy(() -> GqsWebApplication.start("--server.port=0", "--server.address=0.0.0.0"))
        .hasStackTraceContaining("GQS n'écoute que sur ce poste");
  }

  @Test
  void answersInItsOwnFormForABrokenBodyAndForTheErrorAddress() throws IOException {
    assertError(send("POST /api/analyses", host(), "Content-Type: application/json\r\nTransfer-Encoding: chunked\r\n",
        "pas une taille\r\n"), 400, "BAD_REQUEST");
    assertError(get("/error"), 404, "NOT_FOUND");
    assertError(send("DELETE /error", host(), "", ""), 404, "NOT_FOUND");
  }

  @Test
  void ignoresTheConfigurationOfTheCurrentDirectory() throws IOException {
    Path foreign = Path.of("application.properties").toAbsolutePath();
    Files.writeString(foreign, "gqs.essai=lu");
    try (ConfigurableApplicationContext other = GqsWebApplication.start("--server.port=0")) {
      assertThat(other.getEnvironment().getProperty("gqs.essai")).isNull();
    } finally {
      Files.delete(foreign);
    }
  }

  @Test
  void saysWhenItCannotCreateItsDirectory() throws IOException {
    Path other = Files.createTempDirectory(home, "other");
    Files.writeString(other.resolve(".gqs"), "un fichier à la place du dossier");
    System.setProperty("user.home", other.toString());

    assertThatThrownBy(() -> GqsWebApplication.main(new String[0]))
        .hasMessageContaining("Impossible de créer le dossier");
  }

  @ParameterizedTest
  @ValueSource(strings = {"/swagger-ui.html", "/swagger-ui/index.html", "/v3/api-docs", "/v3/api-docs/swagger-config",
      "/webjars/swagger-ui/index.html"})
  void servesNoSwaggerByDefault(String path) throws IOException {
    assertError(get(path), 404, "NOT_FOUND");
  }

  @Test
  void cannotBeShownInsideAnotherPage() throws IOException {
    assertThat(get("/api/analyses/1").headers()).contains("X-Frame-Options: DENY");
  }

  @Test
  void servesSwaggerWhenAsked() throws IOException {
    restartWithSwagger();

    assertThat(get("/swagger-ui.html").status()).isEqualTo(302);
    assertThat(get("/swagger-ui/index.html").status()).isEqualTo(200);
    JsonNode document = mapper.readTree(get("/v3/api-docs").body());
    assertThat(document.path("paths").propertyNames()).containsExactlyInAnyOrder("/api/analyses", "/api/analyses/{id}");
    JsonNode add = document.path("paths").path("/api/analyses").path("post");
    assertThat(add.path("requestBody").toString()).contains("https://github.com/auteur/depot");
    assertThat(add.path("responses").propertyNames()).contains("200", "201");
    // Ni validation en ligne, ni document d'exemple pris sur un autre site.
    assertThat(mapper.readTree(get("/v3/api-docs/swagger-config").body()).path("validatorUrl").stringValue())
        .isEqualTo("none");
    Reply initializer = get("/swagger-ui/swagger-initializer.js");
    assertThat(initializer.status()).isEqualTo(200);
    assertThat(initializer.body()).contains("SwaggerUIBundle").doesNotContain("petstore.swagger.io");
  }

  @ParameterizedTest
  @ValueSource(strings = {"/swagger-ui/index.html", "/v3/api-docs"})
  void protectsSwaggerLikeTheRestOfTheApi(String path) throws IOException {
    restartWithSwagger();

    assertError(send("GET " + path, "evil.example", "", ""), 403, "FORBIDDEN_ORIGIN");
  }

  @ParameterizedTest
  @ValueSource(strings = {"/swagger-ui.html", "/swagger-ui/index.html", "/swagger-ui/swagger-initializer.js",
      "/v3/api-docs", "/v3/api-docs/swagger-config"})
  void asksForTheTokenBeforeShowingSwagger(String path) throws IOException {
    restartWithSwagger();

    assertError(sendAs("", "GET " + path, host(), "", ""), 401, "TOKEN_REQUIRED");
    assertThat(sendAs(basic("gqs", token()), "GET " + path, host(), "", "").status()).isIn(200, 302);
  }

  @Test
  void acceptsTheTokenFromAProgramAndFromABrowser() throws IOException {
    assertThat(sendAs(bearer(token()), "GET /api/analyses", host(), "", "").status()).isEqualTo(200);
    assertThat(sendAs(basic("gqs", token()), "GET /api/analyses", host(), "", "").status()).isEqualTo(200);
  }

  @ParameterizedTest
  @ValueSource(strings = {"/api/analyses", "/api/analyses/1", "/autre", "/error"})
  void answersNothingWithoutTheToken(String path) throws IOException {
    Reply reply = sendAs("", "GET " + path, host(), "", "");

    assertError(reply, 401, "TOKEN_REQUIRED");
    assertThat(reply.headers()).contains("WWW-Authenticate: Basic realm=\"GQS\"", "X-Frame-Options: DENY");
  }

  @Test
  void refusesAWrongTokenInEveryForm() throws IOException {
    for (String authorization : new String[] {bearer(wrongToken()), bearer(""), bearer(token() + "x"),
        basic("gqs", wrongToken()), basic("autre", token()), "Authorization: Basic %%%\r\n",
        "Authorization: " + token() + "\r\n"}) {
      assertError(sendAs(authorization, "GET /api/analyses", host(), "", ""), 401, "TOKEN_REQUIRED");
    }
  }

  @Test
  void doesNotAcceptTheTokenInTheAddress() throws IOException {
    assertError(sendAs("", "GET /api/analyses?token=" + token() + "&access_token=" + token(), host(), "", ""), 401,
        "TOKEN_REQUIRED");
  }

  @Test
  void changesNothingWithoutTheToken() throws IOException {
    add();

    assertError(sendAs("", "DELETE /api/analyses/1", host(), "", ""), 401, "TOKEN_REQUIRED");
    assertError(sendAs(bearer(wrongToken()), "POST /api/analyses", host(), "Content-Type: application/json\r\n",
        "{\"url\":\"https://github.com/owner/other\"}"), 401, "TOKEN_REQUIRED");

    assertThat(mapper.readTree(get("/api/analyses").body()).path("total").longValue()).isEqualTo(1);
    assertThat(get("/api/analyses/1").status()).isEqualTo(200);
  }

  @Test
  void checksTheHostAndTheOriginEvenWithTheToken() throws IOException {
    assertError(sendAs(basic("gqs", token()), "GET /api/analyses", "evil.example", "", ""), 403, "FORBIDDEN_ORIGIN");
    assertError(sendAs(basic("gqs", token()), "GET /api/analyses", host(), "Origin: https://evil.example\r\n", ""), 403,
        "FORBIDDEN_ORIGIN");
  }

  @Test
  void keepsTheTokenAfterARestart() throws IOException {
    String first = token();
    restartWithSwagger();

    assertThat(token()).isEqualTo(first);
    assertThat(Files.readString(home.resolve(".gqs").resolve("api.token"))).isEqualTo(first);
  }

  @Test
  void neverShowsTheTokenInTheLogOrInAnAnswer() throws IOException {
    restartWithSwagger();
    String encoded = basic("gqs", token()).replace("Authorization: Basic ", "").strip();

    for (String authorization : new String[] {bearer(token()), basic("gqs", token()), bearer(token() + "x"),
        // En-têtes mal formés : Tomcat les refuse lui-même, avant les contrôles de GQS.
        "Authorization : Bearer " + token() + "\r\n", "Authorization: Bearer " + token() + "\u0001\r\n",
        "Bearer " + token() + "\r\n", "Authorization : Basic " + encoded + "\r\n"}) {
      for (String request : new String[] {"GET /api/analyses", "GET /autre", "GET /v3/api-docs"}) {
        Reply reply = sendAs(authorization, request, host(), "", "");
        assertThat(reply.headers() + reply.body()).doesNotContain(token(), encoded);
      }
    }

    LoggerFactory.getLogger(getClass()).info("fin des appels");
    assertThat(log.list).as("le journal est bien écouté").isNotEmpty();
    assertNeverLogged(token());
    assertNeverLogged(encoded);
  }

  /** Le jeton est lu pendant le démarrage, avant que le journal soit écouté : la même étape est rejouée ici. */
  @Test
  void logsWhereTheTokenIsButNotItsValue() {
    String loaded = new TokenConfiguration().apiToken().value();

    assertThat(loaded).isEqualTo(token());
    assertThat(log.list).anyMatch(event -> event.getFormattedMessage().contains("api.token"));
    assertNeverLogged(loaded);
  }

  private void restartWithSwagger() {
    application.close();
    application = GqsWebApplication.start("--server.port=0", "--spring.profiles.active=swagger");
    port = ((WebServerApplicationContext) application).getWebServer().getPort();
    recordsTheLog();
  }

  /** À refaire après chaque démarrage : Spring remet le journal à zéro. */
  private void recordsTheLog() {
    log.start();
    ((Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME)).addAppender(log);
  }

  private void add() throws IOException {
    assertThat(post(SUBMISSION).status()).isEqualTo(201);
  }

  private String token() {
    return application.getBean(ApiToken.class).value();
  }

  private static String bearer(String token) {
    return "Authorization: Bearer " + token + "\r\n";
  }

  private static String basic(String user, String token) {
    return "Authorization: Basic "
        + Base64.getEncoder().encodeToString((user + ":" + token).getBytes(StandardCharsets.UTF_8)) + "\r\n";
  }

  /** Un autre jeton de la bonne forme : seul le premier caractère change. */
  private String wrongToken() {
    return (token().startsWith("A") ? "B" : "A") + token().substring(1);
  }

  private void assertNeverLogged(String secret) {
    assertThat(log.list).noneMatch(event -> event.getFormattedMessage().contains(secret)
        || event.getThrowableProxy() != null
            && ThrowableProxyUtil.asString(event.getThrowableProxy()).contains(secret));
  }

  private PostgresProjectQueue queue() {
    return application.getBean(PostgresProjectQueue.class);
  }

  private Path passwordFile() {
    return home.resolve(".gqs").resolve("database.password");
  }

  private String host() {
    return "127.0.0.1:" + port;
  }

  private Reply get(String path) throws IOException {
    return send("GET " + path, host(), "", "");
  }

  private Reply delete(String path) throws IOException {
    return send("DELETE " + path, host(), "", "");
  }

  private Reply post(String body) throws IOException {
    int length = body.getBytes(StandardCharsets.UTF_8).length;
    return send("POST /api/analyses", host(), "Content-Type: application/json\r\nContent-Length: " + length + "\r\n",
        body);
  }

  /** Avec le bon jeton ; {@link #sendAs} permet de le changer ou de l'omettre. */
  private Reply send(String request, String host, String headers, String body) throws IOException {
    return sendAs(bearer(token()), request, host, headers, body);
  }

  private Reply sendAs(String authorization, String request, String host, String headers, String body)
      throws IOException {
    String length = headers.contains("Content-Length") || headers.contains("Transfer-Encoding") || body.isEmpty()
        ? "" : "Content-Length: " + body.getBytes(StandardCharsets.UTF_8).length + "\r\n";
    String message = request + " HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\n" + authorization + headers
        + length + "\r\n" + body;
    try (Socket socket = new Socket(InetAddress.getByName("127.0.0.1"), port)) {
      socket.setSoTimeout(30_000);
      socket.getOutputStream().write(message.getBytes(StandardCharsets.UTF_8));
      String reply = new String(socket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      int end = reply.indexOf("\r\n\r\n");
      String head = reply.substring(0, end);
      String content = reply.substring(end + 4);
      return new Reply(Integer.parseInt(head.substring(9, 12)), head,
          head.contains("Transfer-Encoding: chunked") ? unchunked(content) : content);
    }
  }

  /** Le corps d'une réponse en morceaux : la première ligne donne la taille en octets, l'API répond en un morceau. */
  private static String unchunked(String content) {
    String[] parts = content.split("\r\n");
    StringBuilder body = new StringBuilder();
    for (int i = 1; i < parts.length; i += 2) {
      body.append(parts[i]);
    }
    return body.toString();
  }

  private void assertError(Reply reply, int status, String code) {
    assertThat(reply.status()).as(reply.body()).isEqualTo(status);
    assertThat(mapper.readTree(reply.body()).path("code").stringValue()).isEqualTo(code);
  }
}
