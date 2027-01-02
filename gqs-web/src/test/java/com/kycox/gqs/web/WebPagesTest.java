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
import com.kycox.gqs.adapters.queue.PostgresProjectQueue;
import com.kycox.gqs.adapters.queue.TestDatabase;
import com.kycox.gqs.adapters.verdict.VerdictJson;
import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.AnalysisStep;
import com.kycox.gqs.core.CheckResult;
import com.kycox.gqs.core.CheckStatus;
import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.Judgement;
import com.kycox.gqs.core.QualityMeasures;
import com.kycox.gqs.core.Rating;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.Requester;
import com.kycox.gqs.core.Verdict;
import com.kycox.gqs.core.totp.TotpRegistry;
import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

/** Les vraies pages, servies sur un port libre avec leur propre file. */
class WebPagesTest {

  private static final Requester HERE = new Requester.ThisComputer();

  private static final CommitSha COMMIT = new CommitSha("b9f40e4b637c21843db7714c10d32a7980e495c2");
  private static final String REFRESH = "http-equiv=\"refresh\"";

  private SiteVisitor visitor;
  private String userHome;
  private TestDatabase database;
  private Path home;
  private ConfigurableApplicationContext application;

  @BeforeEach
  void startsTheWeb() throws Exception {
    userHome = System.getProperty("user.home");
    // Sous target, et non un dossier temporaire du système : « mvn clean » l'efface.
    home = Files.createTempDirectory(Path.of("target").toAbsolutePath(), "home");
    System.setProperty("user.home", home.toString());
    database = TestDatabase.emptied();
    database.writePassword(passwordFile());
    System.setProperty("gqs.db.port", Integer.toString(database.port()));
    System.setProperty("gqs.db.name", database.name());
    application = GqsWebApplication.start("--server.port=0");
    SiteVisitor.activateTotp(application.getBean(TotpRegistry.class), SiteVisitor.createAccount());
    visitor = new SiteVisitor(((WebServerApplicationContext) application).getWebServer().getPort());
    visitor.signIn();
  }

  @AfterEach
  void stopsTheWeb() {
    if (visitor != null) {
      visitor.close();
    }
    if (application != null) {
      application.close();
    }
    System.setProperty("user.home", userHome);
    System.clearProperty("gqs.db.port");
    System.clearProperty("gqs.db.name");
  }

  @Test
  void opensOnTheList() throws Exception {
    HttpResponse<String> reply = get("/");

    assertThat(reply.statusCode()).isEqualTo(302);
    assertThat(reply.headers().firstValue("Location")).hasValue("/analyses");
  }

  @Test
  void offersToAddARequestWhenThereIsNone() throws Exception {
    HttpResponse<String> reply = get("/analyses");

    assertThat(reply.statusCode()).isEqualTo(200);
    assertThat(reply.headers().firstValue("Content-Type")).hasValue("text/html;charset=UTF-8");
    assertThat(reply.body()).contains("Aucune demande", "action=\"/analyses\"").doesNotContain("<table", "<nav", "role=\"alert\"");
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

    assertThat(get("/analyses").body()).contains("1 demande<", "Illisible", "Demande modifiée hors de GQS",
        "href=\"/analyses/1/delete\"").doesNotContain("href=\"/analyses/1\"");
  }

  @Test
  void remindsOfTheWorkerWhileARequestWaits() throws Exception {
    add("main");

    assertThat(get("/analyses/1").body()).contains("<title>Demande n° 1 · GQS</title>", "En attente",
        "dossier de GQS", "gqs.jar process --watch</code>", REFRESH, "https://github.com/owner/repo",
        "href=\"/analyses/1/delete\"").doesNotContain("Commencée", "Terminée", "Étapes", "<code>gqs");
  }

  @Test
  void followsARunningRequest() throws Exception {
    add("main");
    queue().takeNext();

    assertThat(get("/analyses/1").body()).contains("En cours", "Commencée", REFRESH)
        .doesNotContain("process --watch", "Terminée", "/delete", "Étapes");
  }

  @Test
  void keepsTheStepsOfARunningRequestAfterItsResult() throws Exception {
    add("main");
    queue().takeNext();
    queue().startStep(1, AnalysisStep.CLONE);
    queue().startStep(1, AnalysisStep.BUILD);

    assertThat(get("/analyses/1").body()).containsSubsequence("<h2>Étapes</h2>",
        "<dt>Clone du dépôt</dt>", "<dd>a duré ", "<dt>Bac à sable : build et tests</dt>", "<dd>en cours depuis ");

    queue().recordFailure(1, "Dépôt introuvable");
    assertThat(get("/analyses/1").body()).contains("<h2>Étapes</h2>", "<dd>a duré ", "<dd>durée inconnue")
        .doesNotContain("en cours depuis");
  }

  @ParameterizedTest
  @CsvSource({"PUBLISHABLE,good,Publiable", "PUBLISHABLE_WITH_WARNINGS,caution,Publiable avec avertissements",
      "REJECTED,bad,Refusé", "UNCERTAIN,caution,Incertain"})
  void showsTheVerdictOfAJudgedRequest(Verdict verdict, String cssClass, String text) throws Exception {
    add("main");
    queue().recordVerdict(1, COMMIT, verdict, "{}");

    assertThat(get("/analyses/1").body())
        .contains("<span class=\"state " + cssClass + "\">" + text + "</span>", COMMIT.value(), "Terminée",
            "Se déconnecter")
        .doesNotContain(REFRESH, "/api/");
  }

  @Test
  void showsTheStepsOfAJudgedRequestBelowItsChecks() throws Exception {
    add("main");
    queue().takeNext();
    queue().startStep(1, AnalysisStep.SONAR);
    queue().finishStep(1);
    judge("", COMMIT);

    assertThat(get("/analyses/1").body())
        .containsSubsequence("Contrôles</h2>", "<h2>Étapes</h2>", "<dt>Analyse Sonar</dt>", "<dd>a duré ");
  }

  @Test
  void explainsAVerdictWithItsChecksAndMeasures() throws Exception {
    add("main");
    judge("2 alertes : <script>alert(1)</script> [[${request.id()}]]", COMMIT);

    assertThat(get("/analyses/1").body())
        .containsSubsequence("Publiable avec avertissements", "<h2 id=\"checks\">Contrôles</h2>", "<th scope=\"row\">Sécurité du code</th>", "Java",
            "<span class=\"state caution\">Avertissement</span>",
            "&lt;script&gt;alert(1)&lt;/script&gt; [[${request.id()}]]",
            "Couverture", "Dépôt entier", "<span class=\"state good\">Réussi</span>", "96,8 % (minimum 80,0 %)",
            "<h2>Mesures de Sonar</h2>", "Duplication", "0,4 %")
        .doesNotContain("<script", "pas lisible");
  }

  /** Le rapport d'un autre commit ne doit pas expliquer celui-ci. */
  @Test
  void keepsTheVerdictWhenItsReportCannotBeTrusted() throws Exception {
    add("main");
    judge("1 alerte", new CommitSha("0".repeat(40)));

    HttpResponse<String> reply = get("/analyses/1");

    assertThat(reply.statusCode()).isEqualTo(200);
    assertThat(reply.body()).contains("Publiable avec avertissements", COMMIT.value(),
        "Le détail de ce verdict n'est pas lisible").doesNotContain("<table", "1 alerte");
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
    HttpResponse<String> format = visitor.send(visitor.request("/analyses").header("Accept", "application/json"));
    HttpResponse<String> method = visitor.post("/analyses/1", "");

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
  void reloadsAPageWhoseAccountCannotBeReadForNow() throws Exception {
    Files.writeString(passwordFile(), "faux");

    HttpResponse<String> reply = get("/analyses");

    assertRefusal(reply, 503, "Comptes impossibles à lire");
    assertThat(reply.body()).contains(REFRESH).doesNotContain("jdbc");
  }

  @Test
  void hidesThePathOfAQueueItCannotRead() throws Exception {
    loseTheQueue();

    HttpResponse<String> reply = get("/analyses");

    assertRefusal(reply, 503, "File d&#39;attente impossible à lire");
    assertThat(reply.body()).contains(REFRESH).doesNotContain("jdbc");
  }

  @ParameterizedTest
  @ValueSource(strings = {"/analyses", "/analyses/42", "/analyses/42/delete", "/style.css"})
  void protectsThePages(String path) throws Exception {
    assertProtected(get(path));
  }

  @Test
  void protectsTheAnswerToAForm() throws Exception {
    assertProtected(post("/analyses", "url=refusee"));
  }

  private static void assertProtected(HttpResponse<String> reply) {
    assertThat(reply.headers().firstValue("Content-Security-Policy").orElseThrow())
        .contains("default-src 'none'", "style-src 'self'", "form-action 'self'",
            "frame-ancestors 'none'").doesNotContain("unsafe");
    assertThat(reply.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
    assertThat(reply.headers().firstValue("Referrer-Policy")).hasValue("same-origin");
    assertThat(reply.headers().firstValue("Cache-Control")).hasValue("no-store");
  }

  @Test
  void servesItsStyleAndNoOtherFile() throws Exception {
    HttpResponse<String> style = get("/style.css");

    assertThat(style.statusCode()).isEqualTo(200);
    assertThat(style.headers().firstValue("Content-Type").orElseThrow()).startsWith("text/css");
    // Hors des pages, la session n'ouvre rien : ces adresses demandent le jeton.
    assertThat(get("/application.properties").statusCode()).isEqualTo(401);
    assertThat(get("/templates/request.html").statusCode()).isEqualTo(401);
  }

  /** Le jeton local, qui ouvre l'API, n'ouvre aucune page : il contournerait le second facteur. */
  @ParameterizedTest
  @ValueSource(strings = {"/", "/analyses", "/analyses/1", "/analyses/1/delete", "/autre/../analyses"})
  void asksToSignInEvenWithTheToken(String path) throws Exception {
    try (SiteVisitor stranger = new SiteVisitor(port())) {
      HttpResponse<String> reply = stranger.send(stranger.request(path)
          .header("Authorization", "Bearer " + application.getBean(ApiToken.class).value()));

      assertThat(reply.statusCode()).isIn(302, 400);
      assertThat(reply.body()).doesNotContain("Demandes");
    }
  }

  @Test
  void opensNoApiCallWithASessionAlone() throws Exception {
    assertThat(visitor.get("/api/analyses").statusCode()).isEqualTo(401);
  }

  @Test
  void addsARepositoryThenShowsItsRequest() throws Exception {
    HttpResponse<String> reply = post("/analyses", "url=+https%3A%2F%2Fgithub.com%2Fowner%2Frepo+&ref=+main+");

    assertSeeOther(reply, "/analyses/1");
    assertThat(get("/analyses/1").body()).contains("owner/repo", "<dd>main</dd>");
  }

  @Test
  void showsTheRequestThatWaitsAlready() throws Exception {
    assertSeeOther(post("/analyses", "url=https://github.com/owner/repo&ref="), "/analyses/1");

    assertSeeOther(post("/analyses", "url=https://github.com/owner/repo&ref="), "/analyses/1");
    assertThat(get("/analyses").body()).contains("1 demande<");
  }

  /** L'administrateur ajoute sous son compte : une demande sans compte n'est pas la sienne (D79). */
  @Test
  void addsTheAdministratorsOwnRequestBesideOneOfThisComputer() throws Exception {
    add("HEAD");

    assertSeeOther(post("/analyses", "url=https://github.com/owner/repo&ref="), "/analyses/2");
  }

  @ParameterizedTest
  @CsvSource({"url=https://ghp_SECRET@github.com/owner/repo,Adresse refusée", "ref=main,Adresse refusée",
      "url=https://github.com/owner/repo&ref=-x,Référence Git refusée"})
  void showsTheFormAgainWithTheReasonOfARefusal(String form, String message) throws Exception {
    HttpResponse<String> reply = post("/analyses", form);

    assertFormAgain(reply, 400, message);
    assertThat(reply.body()).contains("Aucune demande").doesNotContain("SECRET");
  }

  @Test
  void refusesARefThatIsTooLong() throws Exception {
    assertFormAgain(post("/analyses", "url=https://github.com/owner/repo&ref=" + "a".repeat(256)), 400,
        "Référence Git refusée");
  }

  @Test
  void refusesAFormWhenTheQueueIsFull() throws Exception {
    for (int i = 0; i < 100; i++) {
      add("branche" + i);
    }

    assertFormAgain(post("/analyses", "url=https://github.com/owner/repo"), 429, "pleine");
  }

  @Test
  void refusesAFormThatIsTooLarge() throws Exception {
    assertActionRefused(post("/analyses", "url=https://github.com/owner/repo&autre=" + "a".repeat(4096)), 413,
        "4 Ko au plus");
    assertThat(get("/analyses").body()).contains("Aucune demande");
  }

  @Test
  void refusesAFormThatIsBadlyEncoded() throws Exception {
    assertActionRefused(post("/analyses", "url=%zz"), 400, "Requête refusée");
  }

  /** Un formulaire des pages : le message de GQS, puis celui de Tomcat, recopient la valeur reçue. */
  @ParameterizedTest
  @CsvSource({"url=https://ghp_SECRET@github.com/owner/repo,Adresse refusée",
      "url=https://ghp_SECRET@github.com/owner/repo%zz,Requête refusée"})
  void neverLogsTheAddressRefusedInAForm(String form, String message) throws Exception {
    ListAppender<ILoggingEvent> log = new ListAppender<>();
    log.start();
    Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    root.addAppender(log);

    HttpResponse<String> reply = post("/analyses", form);

    assertThat(reply.statusCode()).isEqualTo(400);
    assertThat(reply.body()).contains(message).doesNotContain("SECRET");
    root.detachAppender(log);
    assertThat(log.list).noneMatch(event -> event.getFormattedMessage().contains("SECRET")
        || event.getThrowableProxy() != null
            && ThrowableProxyUtil.asString(event.getThrowableProxy()).contains("SECRET"));
  }

  @Test
  void asksBeforeDeletingARequest() throws Exception {
    add("main");

    HttpResponse<String> reply = get("/analyses/1/delete");

    assertThat(reply.statusCode()).isEqualTo(200);
    assertThat(reply.body()).contains("Supprimer cette demande ?", "owner/repo", "<dd>main</dd>",
        "method=\"post\" action=\"/analyses/1/delete\"", "Annuler").doesNotContain(REFRESH);
    assertThat(queue().find(1, HERE)).isPresent();
  }

  @Test
  void deletesAWaitingRequest() throws Exception {
    add("main");

    assertSeeOther(post("/analyses/1/delete", ""), "/analyses");

    assertThat(queue().find(1, HERE)).isEmpty();
    assertActionRefused(post("/analyses/1/delete", ""), 404, "Rien à cette adresse");
  }

  @Test
  void deletesARequestThatCanNoLongerBeRead() throws Exception {
    add("main");
    damageTheRequests();

    assertThat(get("/analyses/1/delete").body()).contains("Supprimer cette demande ?", "n° 1", "modifiée hors de GQS")
        .doesNotContain("Dépôt</dt>");
    assertSeeOther(post("/analyses/1/delete", ""), "/analyses");
    assertThat(get("/analyses").body()).contains("Aucune demande");
  }

  @Test
  void keepsARequestThatIsRunning() throws Exception {
    add("main");
    queue().takeNext();

    assertRefusal(get("/analyses/1/delete"), 409, "Seule une demande en attente");
    assertActionRefused(post("/analyses/1/delete", ""), 409, "Seule une demande en attente");
    assertThat(queue().find(1, HERE)).isPresent();
  }

  @Test
  void keepsAFinishedRequestThatCanNoLongerBeRead() throws Exception {
    add("main");
    queue().recordFailure(1, "Dépôt introuvable");
    damageTheRequests();

    assertActionRefused(post("/analyses/1/delete", ""), 409, "Seule une demande en attente");
    assertThat(get("/analyses").body()).contains("1 demande<");
  }

  @Test
  void hasNothingToConfirmForAnUnknownNumber() throws Exception {
    assertRefusal(get("/analyses/42/delete"), 404, "Rien à cette adresse");
  }

  /** Recharger relirait l'adresse sans refaire l'action. */
  @Test
  void doesNotReloadAnActionThatFailed() throws Exception {
    loseTheQueue();

    assertActionRefused(post("/analyses/1/delete", ""), 503, "File d&#39;attente impossible à lire");
    assertActionRefused(post("/analyses", "url=https://github.com/owner/repo"), 503, "File d&#39;attente impossible");
    assertActionRefused(post("/analyses", "url=refusee"), 503, "File d&#39;attente impossible");
  }

  @Test
  void changesNothingForAFormWithoutItsOrigin() throws Exception {
    add("main");

    assertActionRefused(visitor.send(visitor.formRequest("/analyses/1/delete", "")), 403, "hors d&#39;un autre site");
    assertActionRefused(visitor.send(visitor.formRequest("/analyses", "url=https://github.com/owner/autre")), 403, "hors d&#39;un autre site");

    assertThat(get("/analyses").body()).contains("1 demande<", "owner/repo");
  }

  @ParameterizedTest
  @ValueSource(strings = {"https://evil.example", "null", "http://127.0.0.1:1"})
  void changesNothingForAnotherSite(String origin) throws Exception {
    add("main");

    assertThat(visitor.send(visitor.formRequest("/analyses/1/delete", "").header("Origin", origin)).statusCode())
        .isEqualTo(403);
    assertThat(visitor
        .send(visitor.formRequest("/analyses", "url=https://github.com/owner/autre").header("Origin", origin)).statusCode())
        .isEqualTo(403);
    assertThat(get("/analyses").body()).contains("1 demande<", "owner/repo");
  }

  @Test
  void changesNothingWithoutASession() throws Exception {
    add("main");

    try (SiteVisitor stranger = new SiteVisitor(port())) {
      stranger.get("/login");
      assertThat(stranger.post("/analyses/1/delete", "").statusCode()).isEqualTo(302);
    }
    assertThat(queue().find(1, HERE)).isPresent();
  }

  @Test
  void changesNothingForAFormWithoutItsCsrfToken() throws Exception {
    add("main");

    HttpResponse<String> reply = visitor.send(visitor.request("/analyses/1/delete")
        .header("Origin", "http://127.0.0.1:" + port())
        .header("Content-Type", "application/x-www-form-urlencoded")
        .POST(HttpRequest.BodyPublishers.noBody()));

    assertThat(reply.statusCode()).isEqualTo(303);
    assertThat(queue().find(1, HERE)).isPresent();
  }

  /** Le navigateur ne doit pas refuser une adresse que GQS accepte, comme une écrite avec des majuscules. */
  @ParameterizedTest
  @CsvSource({"https://github.com/owner/repo,true", "https://GitHub.com/owner/repo/,true",
      "HTTPS://GITHUB.COM/owner/repo,true", "https://gitlab.com/owner/repo,false", "http://github.com/owner/repo,false"})
  void letsTheBrowserSendTheAddressesThatGqsAccepts(String address, boolean sent) throws Exception {
    Matcher field = Pattern.compile("pattern=\"([^\"]+)\"").matcher(get("/analyses").body());

    assertThat(field.find()).isTrue();
    assertThat(address.matches(field.group(1))).isEqualTo(sent);
  }

  @Test
  void showsAMemberOnlyItsOwnRequests() throws Exception {
    add("celle-de-ce-poste");
    try (SiteVisitor member = member()) {
      assertSeeOther(member.post("/analyses", SiteVisitor.form("url", "https://github.com/owner/repo", "ref", "mienne")),
          "/analyses/2");

      assertThat(member.get("/analyses").body()).contains("1 demande<", ">mienne<")
          .doesNotContain("celle-de-ce-poste", ">Par<");
      assertThat(member.get("/analyses/2").body()).contains("mienne").doesNotContain("Ajoutée par");
    }
  }

  @Test
  void answersAMemberAboutAnotherRequestAsAboutAnUnknownNumber() throws Exception {
    add("main");
    try (SiteVisitor member = member()) {
      for (String page : new String[] {"", "/delete"}) {
        HttpResponse<String> another = member.get("/analyses/1" + page);
        assertThat(another.statusCode()).isEqualTo(404);
        assertThat(another.body()).isEqualTo(member.get("/analyses/42" + page).body());
      }
      member.get("/analyses");
      assertThat(member.post("/analyses/1/delete", "").statusCode()).isEqualTo(404);
    }
    assertThat(queue().find(1, HERE)).isPresent();
  }

  @Test
  void keepsTheOtherRequestsHiddenWhenTheFormIsShownAgain() throws Exception {
    add("celle-de-ce-poste");
    try (SiteVisitor member = member()) {
      member.get("/analyses");
      HttpResponse<String> reply = member.post("/analyses", SiteVisitor.form("url", "pas une adresse"));

      assertFormAgain(reply, 400, "Adresse refusée");
      assertThat(reply.body()).doesNotContain("celle-de-ce-poste", "<table");
    }
  }

  @Test
  void refusesAFormWhenTheMemberHasReachedItsQuota() throws Exception {
    try (SiteVisitor member = member()) {
      member.get("/analyses");
      for (int i = 0; i < 3; i++) {
        member.post("/analyses", SiteVisitor.form("url", "https://github.com/owner/repo", "ref", "branche" + i));
      }

      assertFormAgain(member.post("/analyses", SiteVisitor.form("url", "https://github.com/owner/repo")), 429,
          "Quota atteint : 3 demandes en attente");
    }
  }

  @Test
  void showsTheAdministratorWhoAddedEachRequest() throws Exception {
    add("celle-de-ce-poste");
    try (SiteVisitor member = member()) {
      member.post("/analyses", SiteVisitor.form("url", "https://github.com/owner/repo", "ref", "du-membre"));
    }

    assertThat(get("/analyses").body()).containsSubsequence(">Par<", ">du-membre<", ">membre<", ">celle-de-ce-poste<",
        ">ce poste<");
    assertThat(get("/analyses/2").body()).containsSubsequence("Ajoutée par", ">membre<");
  }

  /** Un utilisateur connecté, créé sans passer par la page d'inscription. */
  private SiteVisitor member() throws Exception {
    long account = SiteVisitor.createAccount("membre", AccountRole.USER);
    SiteVisitor.activateTotp(application.getBean(TotpRegistry.class), account);
    SiteVisitor member = new SiteVisitor(port());
    member.signInAs("membre");
    return member;
  }

  private void add(String ref) {
    queue().add(new RepositoryUrl("owner", "repo"), new GitRef(ref), HERE);
  }

  /** Un rapport écrit comme par {@code gqs process}. */
  private void judge(String warning, CommitSha reported) {
    Judgement judgement = new Judgement(List.of(
        new CheckResult("global", "coverage", CheckStatus.PASSED, OptionalDouble.of(96.8), OptionalDouble.of(80), ""),
        new CheckResult("java", "security", CheckStatus.WARNING, OptionalDouble.empty(), OptionalDouble.empty(), warning)));
    QualityMeasures measures = new QualityMeasures(Optional.of(96.8), 0.4, 4844, 0, 0, 0, Rating.A, Rating.A, Rating.A);
    String report = new VerdictJson().render("owner/repo", reported.value(), judgement, measures);
    queue().recordVerdict(1, COMMIT, judgement.verdict(), report);
  }

  private void damageTheRequests() throws SQLException {
    try (Connection connection = database.connect();
        Statement statement = connection.createStatement()) {
      statement.execute("UPDATE queued_project SET added_at = 'hier'");
    }
  }

  /** La file seule devient illisible : les comptes, relus à chaque page, le restent. */
  private void loseTheQueue() throws SQLException {
    // La première page a mis le schéma à jour : la table existe.
    assertThat(queue().hasWaiting()).isFalse();
    try (Connection connection = database.connect();
        Statement statement = connection.createStatement()) {
      statement.execute("ALTER TABLE queued_project RENAME TO lost_queue");
    }
  }

  private PostgresProjectQueue queue() {
    return application.getBean(PostgresProjectQueue.class);
  }

  private Path passwordFile() {
    return home.resolve(".gqs").resolve("database.password");
  }

  private int port() {
    return ((WebServerApplicationContext) application).getWebServer().getPort();
  }

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    return visitor.get(path);
  }

  private HttpResponse<String> post(String path, String form) throws IOException, InterruptedException {
    return visitor.post(path, form);
  }

  private static void assertSeeOther(HttpResponse<String> reply, String path) {
    assertThat(reply.statusCode()).as(reply.body()).isEqualTo(303);
    assertThat(reply.headers().firstValue("Location")).hasValue(path);
  }

  private static void assertFormAgain(HttpResponse<String> reply, int status, String message) {
    assertThat(reply.statusCode()).isEqualTo(status);
    assertThat(reply.body()).containsSubsequence("action=\"/analyses\"", "role=\"alert\"", message, "name=\"url\"");
  }

  private static void assertActionRefused(HttpResponse<String> reply, int status, String message) {
    assertThat(reply.statusCode()).as(reply.body()).isEqualTo(status);
    assertThat(reply.headers().firstValue("Content-Type")).hasValue("text/html;charset=UTF-8");
    assertThat(reply.body()).contains("Action impossible", message).doesNotContain(REFRESH);
  }

  private static void assertRefusal(HttpResponse<String> reply, int status, String message) {
    assertThat(reply.statusCode()).isEqualTo(status);
    assertThat(reply.headers().firstValue("Content-Type")).hasValue("text/html;charset=UTF-8");
    assertThat(reply.body()).contains("Impossible d&#39;afficher cette page", message);
  }
}
