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

import com.kycox.gqs.adapters.home.ApiToken;
import com.kycox.gqs.adapters.queue.SqliteProjectQueue;
import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.Verdict;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

/** Les vraies pages, servies sur un port libre avec leur propre file. */
class WebPagesTest {

  private static final CommitSha COMMIT = new CommitSha("b9f40e4b637c21843db7714c10d32a7980e495c2");
  private static final String REFRESH = "http-equiv=\"refresh\"";

  private final HttpClient browser = HttpClient.newHttpClient();
  private String userHome;
  private Path home;
  private ConfigurableApplicationContext application;

  @BeforeEach
  void startsTheWeb() throws IOException {
    userHome = System.getProperty("user.home");
    // Sous target, et non un dossier temporaire : Windows garde le code natif de SQLite ouvert jusqu'à la fin des tests.
    home = Files.createTempDirectory(Path.of("target").toAbsolutePath(), "home");
    System.setProperty("user.home", home.toString());
    application = GqsWebApplication.start("--server.port=0");
  }

  @AfterEach
  void stopsTheWeb() {
    browser.close();
    if (application != null) {
      application.close();
    }
    System.setProperty("user.home", userHome);
  }

  @Test
  void opensOnTheList() throws Exception {
    HttpResponse<String> reply = get("/");

    assertThat(reply.statusCode()).isEqualTo(302);
    assertThat(reply.headers().firstValue("Location")).hasValue("/analyses");
  }

  @Test
  void saysHowToAddARequestWhenThereIsNone() throws Exception {
    HttpResponse<String> reply = get("/analyses");

    assertThat(reply.statusCode()).isEqualTo(200);
    assertThat(reply.headers().firstValue("Content-Type")).hasValue("text/html;charset=UTF-8");
    assertThat(reply.body()).contains("Aucune demande", "gqs add").doesNotContain("<table", "<nav");
    assertThat(get("/analyses?page=2").body()).contains("Aucune demande").doesNotContain("Rien sur cette page");
  }

  @Test
  void listsEveryStateLatestFirst() throws Exception {
    for (String ref : new String[] {"HEAD", "failed", "running", "waiting"}) {
      add(ref);
    }
    queue().recordVerdict(1, COMMIT, Verdict.REJECTED, "{}");
    queue().recordFailure(2, "Dépôt introuvable");
    queue().takeNext();

    String page = get("/analyses").body();

    assertThat(page).contains("4 demandes", "href=\"/analyses/1\"", "owner/repo", "branche par défaut")
        .containsSubsequence("En attente", "En cours", "Échec", "Refusé")
        .doesNotContain(REFRESH, "<nav");
  }

  @Test
  void splitsTheListIntoPages() throws Exception {
    for (int i = 1; i <= 41; i++) {
      add("branche" + i);
      queue().recordFailure(i, "Dépôt introuvable");
    }

    assertThat(get("/analyses").body()).contains("Page 1 sur 3", "/analyses?page=2", ">branche41<")
        .doesNotContain("Plus récentes", ">branche21<");
    assertThat(get("/analyses?page=2").body()).contains("Page 2 sur 3", "/analyses?page=1", "/analyses?page=3");
    assertThat(get("/analyses?page=3").body()).contains("Page 3 sur 3", ">branche1<").doesNotContain("Plus anciennes");
    assertThat(get("/analyses?page=4").body()).contains("Rien sur cette page").doesNotContain("<table", "<nav");
  }

  @Test
  void keepsAnUnreadableRequestInTheList() throws Exception {
    add("main");
    damageTheRequests();

    assertThat(get("/analyses").body()).contains("1 demande<", "Illisible", "Demande modifiée hors de GQS")
        .doesNotContain("href=\"/analyses/1\"");
  }

  @Test
  void remindsOfTheWorkerWhileARequestWaits() throws Exception {
    add("main");

    assertThat(get("/analyses/1").body()).contains("<title>Demande n° 1 · GQS</title>", "En attente",
        "gqs process --watch", REFRESH, "https://github.com/owner/repo").doesNotContain("Commencée", "Terminée");
  }

  @Test
  void followsARunningRequest() throws Exception {
    add("main");
    queue().takeNext();

    assertThat(get("/analyses/1").body()).contains("En cours", "Commencée", REFRESH)
        .doesNotContain("gqs process --watch", "Terminée");
  }

  @ParameterizedTest
  @CsvSource({"PUBLISHABLE,good,Publiable", "PUBLISHABLE_WITH_WARNINGS,caution,Publiable avec avertissements",
      "REJECTED,bad,Refusé", "UNCERTAIN,caution,Incertain"})
  void showsTheVerdictOfAJudgedRequest(Verdict verdict, String cssClass, String text) throws Exception {
    add("main");
    queue().recordVerdict(1, COMMIT, verdict, "{}");

    assertThat(get("/analyses/1").body())
        .contains("<span class=\"state " + cssClass + "\">" + text + "</span>", COMMIT.value(), "Terminée",
            "href=\"/api/analyses/1\"")
        .doesNotContain(REFRESH);
  }

  @Test
  void showsTheReasonOfAFailureAsPlainText() throws Exception {
    add("main");
    queue().recordFailure(1, "<script>alert(1)</script> [[${request.id()}]]\nC:\\Users\\secret");

    assertThat(get("/analyses/1").body())
        .contains("Échec", "&lt;script&gt;alert(1)&lt;/script&gt; [[${request.id()}]]")
        .doesNotContain("<script", "secret", REFRESH);
  }

  @ParameterizedTest
  @CsvSource({"/analyses/42,404,Rien à cette adresse", "/analyses/un,404,Rien à cette adresse",
      "/analyses?page=0,400,Page refusée"})
  void explainsARefusalInAPage(String path, int status, String message) throws Exception {
    HttpResponse<String> reply = get(path);

    assertRefusal(reply, status, message);
    assertThat(reply.body()).doesNotContain(REFRESH);
  }

  /** Aucune page n'est encore choisie : la réponse est celle de l'API. */
  @Test
  void refusesAnotherFormatOrMethodInJson() throws Exception {
    HttpRequest.Builder json = authorized("/analyses").header("Accept", "application/json");
    HttpRequest.Builder post = authorized("/analyses").POST(HttpRequest.BodyPublishers.noBody());

    HttpResponse<String> format = browser.send(json.build(), HttpResponse.BodyHandlers.ofString());
    HttpResponse<String> method = browser.send(post.build(), HttpResponse.BodyHandlers.ofString());

    assertThat(format.statusCode()).isEqualTo(406);
    assertThat(format.body()).contains("NOT_ACCEPTABLE");
    assertThat(method.statusCode()).isEqualTo(405);
    assertThat(method.body()).contains("METHOD_NOT_ALLOWED");
  }

  @Test
  void explainsAnUnreadableRequestInAPage() throws Exception {
    add("main");
    damageTheRequests();

    assertRefusal(get("/analyses/1"), 500, "modifiée hors de GQS");
  }

  @Test
  void hidesThePathOfAQueueItCannotRead() throws Exception {
    Files.writeString(database(), "ce fichier n'est pas une base SQLite, et il est assez long pour le montrer");

    HttpResponse<String> reply = get("/analyses");

    assertRefusal(reply, 503, "File d&#39;attente impossible à lire");
    assertThat(reply.body()).contains(REFRESH).doesNotContain("queue.db");
  }

  @ParameterizedTest
  @ValueSource(strings = {"/analyses", "/analyses/42", "/style.css"})
  void protectsThePages(String path) throws Exception {
    HttpResponse<String> reply = get(path);

    assertThat(reply.headers().firstValue("Content-Security-Policy").orElseThrow())
        .contains("default-src 'none'", "style-src 'self'", "frame-ancestors 'none'").doesNotContain("unsafe");
    assertThat(reply.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
    assertThat(reply.headers().firstValue("Referrer-Policy")).hasValue("same-origin");
    assertThat(reply.headers().firstValue("Cache-Control")).hasValue("no-store");
  }

  @Test
  void servesItsStyleAndNoOtherFile() throws Exception {
    HttpResponse<String> style = get("/style.css");

    assertThat(style.statusCode()).isEqualTo(200);
    assertThat(style.headers().firstValue("Content-Type").orElseThrow()).startsWith("text/css");
    assertThat(get("/application.properties").statusCode()).isEqualTo(404);
    assertThat(get("/templates/request.html").statusCode()).isEqualTo(404);
  }

  @ParameterizedTest
  @ValueSource(strings = {"/", "/analyses", "/analyses/1", "/style.css"})
  void asksForTheToken(String path) throws Exception {
    assertThat(browser.send(HttpRequest.newBuilder(address(path)).build(), HttpResponse.BodyHandlers.ofString())
        .statusCode()).isEqualTo(401);
  }

  private void add(String ref) {
    queue().add(new RepositoryUrl("owner", "repo"), new GitRef(ref));
  }

  private void damageTheRequests() throws SQLException {
    try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database());
        Statement statement = connection.createStatement()) {
      statement.execute("UPDATE queued_project SET added_at = 'hier'");
    }
  }

  private SqliteProjectQueue queue() {
    return application.getBean(SqliteProjectQueue.class);
  }

  private Path database() {
    return home.resolve(".gqs").resolve("queue.db");
  }

  private URI address(String path) {
    int port = ((WebServerApplicationContext) application).getWebServer().getPort();
    return URI.create("http://127.0.0.1:" + port + path);
  }

  private HttpRequest.Builder authorized(String path) {
    return HttpRequest.newBuilder(address(path))
        .header("Authorization", "Bearer " + application.getBean(ApiToken.class).value());
  }

  /** Comme un navigateur : il préfère le HTML, et accepte le reste. */
  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    HttpRequest request = authorized(path)
        .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
        .build();
    return browser.send(request, HttpResponse.BodyHandlers.ofString());
  }

  private static void assertRefusal(HttpResponse<String> reply, int status, String message) {
    assertThat(reply.statusCode()).isEqualTo(status);
    assertThat(reply.headers().firstValue("Content-Type")).hasValue("text/html;charset=UTF-8");
    assertThat(reply.body()).contains("Impossible d'afficher cette page", message);
  }
}
