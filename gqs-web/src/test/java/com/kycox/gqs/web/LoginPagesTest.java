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

import com.kycox.gqs.adapters.queue.TestDatabase;
import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.Username;
import com.kycox.gqs.core.login.AccountAdministration;
import com.kycox.gqs.core.login.AccountLookup;
import com.kycox.gqs.core.login.StoredAccount;
import com.kycox.gqs.core.totp.StoredTotp;
import com.kycox.gqs.core.totp.TotpRegistry;
import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

class LoginPagesTest {

  private static final Pattern SHOWN_SECRET = Pattern.compile("<p><code>([A-Z2-7]{52})</code></p>");

  private String userHome;
  private Path home;
  private ConfigurableApplicationContext application;
  private SiteVisitor visitor;
  private long account;

  @BeforeEach
  void startsTheWebWithOneAccount() throws IOException {
    userHome = System.getProperty("user.home");
    home = Files.createTempDirectory(Path.of("target").toAbsolutePath(), "home");
    System.setProperty("user.home", home.toString());
    TestDatabase database = TestDatabase.emptied();
    database.writePassword(home.resolve(".gqs").resolve("database.password"));
    System.setProperty("gqs.db.port", Integer.toString(database.port()));
    System.setProperty("gqs.db.name", database.name());
    application = GqsWebApplication.start("--server.port=0");
    account = SiteVisitor.createAccount();
    visitor = new SiteVisitor(((WebServerApplicationContext) application).getWebServer().getPort());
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
  void opensNoPageWithThePasswordAlone() throws Exception {
    visitor.get("/login");
    activateTotp();

    HttpResponse<String> reply = givePassword(SiteVisitor.PASSWORD);

    assertSentTo(reply, 303, "/login/code");
    assertSentTo(visitor.get("/analyses"), 302, "/login");
    assertThat(visitor.get("/login/code").body()).contains("Code à 6 chiffres", "action=\"/login/code\"");
    assertSentTo(visitor.post("/analyses", "url=https://github.com/owner/repo"), 302, "/login");
  }

  @Test
  void signsInWithTheCodeOfTheApplicationAndChangesTheSessionEachTime() throws Exception {
    visitor.get("/login");
    activateTotp();
    givePassword(SiteVisitor.PASSWORD);
    String beforeTheCode = visitor.cookie("GQS_SESSION");
    visitor.get("/login/code");

    HttpResponse<String> reply = giveCode("/login/code", SiteVisitor.currentCode(SiteVisitor.SECRET.bytes()));

    assertSentTo(reply, 303, "/analyses");
    assertThat(beforeTheCode).isNotEmpty();
    assertThat(visitor.cookie("GQS_SESSION")).isNotEmpty().isNotEqualTo(beforeTheCode);
    assertThat(visitor.get("/analyses").body()).contains("<span>admin</span>", "Se déconnecter");
    try (SiteVisitor thief = new SiteVisitor(port())) {
      assertSentTo(thief.send(thief.request("/analyses").header("Cookie", "GQS_SESSION=" + beforeTheCode)), 302,
          "/login");
    }
  }

  @Test
  void refusesAWrongPasswordAndAnUnknownNameAlikeWithoutRepeatingThem() throws Exception {
    visitor.get("/login");
    HttpResponse<String> wrong = givePassword("un mot de passe faux");
    HttpResponse<String> unknown =
        visitor.post("/login", SiteVisitor.form("username", "mallory", "password", SiteVisitor.PASSWORD));

    for (HttpResponse<String> reply : new HttpResponse[] {wrong, unknown}) {
      assertThat(reply.statusCode()).isEqualTo(401);
      assertThat(reply.body()).contains("Nom ou mot de passe refusé.").doesNotContain("mallory", "faux");
    }
  }

  @Test
  void refusesAWrongCode() throws Exception {
    visitor.get("/login");
    activateTotp();
    givePassword(SiteVisitor.PASSWORD);
    visitor.get("/login/code");

    HttpResponse<String> reply = giveCode("/login/code", "ZZZZ-ZZZZ-ZZZZ-ZZZZ");

    assertThat(reply.statusCode()).isEqualTo(401);
    assertThat(reply.body()).contains("Code refusé.");
    assertSentTo(visitor.get("/analyses"), 302, "/login");
  }

  @Test
  void activatesTheTotpAtTheFirstSignIn() throws Exception {
    visitor.get("/login");
    assertSentTo(givePassword(SiteVisitor.PASSWORD), 303, "/login/activate");

    HttpResponse<String> shown = visitor.get("/login/activate");
    String secret = secretOf(shown);
    assertThat(shown.body()).contains("<svg", "fill=\"#ffffff\"", "viewBox=\"0 0 ");
    assertThat(shown.headers().firstValue("Cache-Control")).hasValue("no-store");
    // Ni un rechargement ni un code faux ne remplacent le secret déjà scanné.
    assertThat(secretOf(visitor.get("/login/activate"))).isEqualTo(secret);
    HttpResponse<String> wrong = giveCode("/login/activate", "abcdef");
    assertThat(wrong.statusCode()).isEqualTo(401);
    assertThat(secretOf(wrong)).isEqualTo(secret);

    HttpRequest.Builder activation = visitor.formRequest("/login/activate", "code=" + currentCodeOf(account))
        .header("Origin", "http://127.0.0.1:" + port());
    HttpResponse<String> codes = visitor.send(activation);

    assertThat(codes.statusCode()).isEqualTo(200);
    assertThat(codes.body()).contains("Vos codes de secours").containsPattern("<code>[A-Z2-7]{4}-");
    assertThat(codes.body().split("<li>")).hasSize(11);
    assertThat(codes.headers().firstValue("Cache-Control")).hasValue("no-store");
    assertThat(visitor.get("/analyses").statusCode()).isEqualTo(200);
    // Le formulaire renvoyé (page rechargée) ne redonne rien.
    assertSentTo(visitor.send(activation), 303, "/analyses");
  }

  @Test
  void sendsAnActivationOfAnActiveTotpBackToTheCode() throws Exception {
    visitor.get("/login");
    activateTotp();
    givePassword(SiteVisitor.PASSWORD);

    assertSentTo(visitor.get("/login/activate"), 303, "/login/code");
  }

  @Test
  void sendsBackToTheCodeAnActivationThatAnotherBrowserHasDone() throws Exception {
    visitor.get("/login");
    givePassword(SiteVisitor.PASSWORD);
    visitor.get("/login/activate");
    activateTotp();

    assertSentTo(giveCode("/login/activate", "000000"), 303, "/login/code");
  }

  @Test
  void asksForThePasswordBeforeAnySecondFactor() throws Exception {
    visitor.get("/login");

    assertSentTo(visitor.get("/login/code"), 303, "/login?expired");
    assertSentTo(visitor.get("/login/activate"), 303, "/login?expired");
    assertSentTo(giveCode("/login/code", "123456"), 303, "/login?expired");
    assertSentTo(giveCode("/login/activate", "123456"), 303, "/login?expired");
  }

  @Test
  void sendsAFormWithoutItsCsrfTokenBackToThePassword() throws Exception {
    HttpResponse<String> reply = givePassword(SiteVisitor.PASSWORD);

    assertSentTo(reply, 303, "/login?expired");
    assertThat(visitor.get("/login?expired").body()).contains("La page avait expiré");
  }

  @Test
  void refusesASignInFormWithoutItsOrigin() throws Exception {
    visitor.get("/login");

    HttpResponse<String> reply = visitor.send(
        visitor.formRequest("/login", SiteVisitor.form("username", "admin", "password", SiteVisitor.PASSWORD)));

    assertThat(reply.statusCode()).isEqualTo(403);
  }

  @Test
  void makesTheVisitorWaitAfterTooManyAttempts() throws Exception {
    visitor.get("/login");
    // L'attente double à chaque essai : même sur un poste lent, un essai finit par arriver trop tôt.
    for (int attempt = 0; attempt < 12 && givePassword("un mot de passe faux").statusCode() != 429; attempt++) {
      assertThat(attempt).isLessThan(11);
    }

    HttpResponse<String> reply = givePassword(SiteVisitor.PASSWORD);

    assertThat(reply.statusCode()).isEqualTo(429);
    assertThat(reply.body()).contains("Trop d&#39;essais. Réessayez dans ");
  }

  @Test
  void signsUpAUserWhoActivatesTheTotpAndSeesTheList() throws Exception {
    assertThat(visitor.get("/login").body()).contains("href=\"/signup\"");
    assertThat(visitor.get("/signup").body()).contains("SHA-256", "action=\"/signup\"");

    // Le rôle demandé par le formulaire est ignoré.
    assertSentTo(signUp("Nouveau", SiteVisitor.PASSWORD, "&role=ADMIN"), 303, "/login/activate");
    assertSentTo(visitor.get("/analyses"), 302, "/login");

    visitor.get("/login/activate");
    long signedUp = findAccount("nouveau").orElseThrow().id();
    giveCode("/login/activate", currentCodeOf(signedUp));

    assertThat(visitor.get("/analyses").body()).contains("<span>nouveau</span>");
    assertThat(storedRole("nouveau")).isEqualTo(AccountRole.USER);
  }

  @Test
  void refusesATakenNameWhateverItsCase() throws Exception {
    visitor.get("/signup");

    HttpResponse<String> reply = signUp("ADMIN", SiteVisitor.PASSWORD, "");

    assertThat(reply.statusCode()).isEqualTo(409);
    assertThat(reply.body()).contains("Ce nom de compte est déjà pris.");
  }

  @Test
  void saysWhatIsWrongWithASignUpWithoutRepeatingIt() throws Exception {
    visitor.get("/signup");

    HttpResponse<String> name = signUp("mal lory", SiteVisitor.PASSWORD, "");
    HttpResponse<String> password = signUp("mallory", "trop court", "");
    HttpResponse<String> confirmation = visitor.post("/signup", SiteVisitor.form(
        "username", "mallory", "password", SiteVisitor.PASSWORD, "confirmation", "un autre mot de passe"));

    assertThat(name.body()).contains("Nom de compte refusé").doesNotContain("mal lory");
    assertThat(password.body()).contains("Mot de passe refusé").doesNotContain("trop court", "mallory");
    assertThat(confirmation.body()).contains("Les deux mots de passe sont différents.");
    for (HttpResponse<String> reply : new HttpResponse[] {name, password, confirmation}) {
      assertThat(reply.statusCode()).isEqualTo(400);
    }
    assertThat(findAccount("mallory")).isEmpty();
  }

  @Test
  void makesNewcomersWaitWithoutDelayingTheSignIn() throws Exception {
    visitor.get("/signup");
    // L'attente double à chaque essai : même sur un poste lent, un essai finit par arriver trop tôt. Le refus vérifié est
    // le premier : un essai suivant pourrait tomber après la fin de l'attente.
    int attempt = 0;
    HttpResponse<String> reply = signUp("nouveau0", SiteVisitor.PASSWORD, "");
    while (reply.statusCode() != 429) {
      assertThat(attempt).isLessThan(11);
      reply = signUp("nouveau" + ++attempt, SiteVisitor.PASSWORD, "");
    }

    assertThat(reply.body()).contains("Trop d&#39;inscriptions en ce moment. Réessayez dans ");
    assertThat(findAccount("nouveau" + attempt)).isEmpty();
    visitor.get("/login");
    assertThat(givePassword(SiteVisitor.PASSWORD).statusCode()).isEqualTo(303);
  }

  @Test
  void refusesASignUpFormWithoutItsOriginOrItsCsrfToken() throws Exception {
    String filled = SiteVisitor.form(
        "username", "nouveau", "password", SiteVisitor.PASSWORD, "confirmation", SiteVisitor.PASSWORD);

    assertSentTo(visitor.post("/signup", filled), 303, "/login?expired");
    visitor.get("/signup");

    assertThat(visitor.send(visitor.formRequest("/signup", filled)).statusCode()).isEqualTo(403);
    assertThat(findAccount("nouveau")).isEmpty();
  }

  @Test
  void closesTheOpenSessionsOfADisabledAccountEvenOnceEnabledAgain() throws Exception {
    long alice = SiteVisitor.createAccount("alice", AccountRole.USER);
    SiteVisitor.activateTotp(application.getBean(TotpRegistry.class), alice);
    visitor.signInAs("alice");
    AccountAdministration accounts = application.getBean(AccountAdministration.class);

    accounts.disable(alice);
    accounts.enable(alice);

    assertSentTo(visitor.get("/analyses"), 303, "/login?expired");
    assertSentTo(visitor.get("/analyses"), 302, "/login");
  }

  @Test
  void refusesADisabledAccountLikeAWrongPassword() throws Exception {
    long alice = SiteVisitor.createAccount("alice", AccountRole.USER);
    application.getBean(AccountAdministration.class).disable(alice);
    visitor.get("/login");

    HttpResponse<String> reply =
        visitor.post("/login", SiteVisitor.form("username", "alice", "password", SiteVisitor.PASSWORD));

    assertThat(reply.statusCode()).isEqualTo(401);
    assertThat(reply.body()).contains("Nom ou mot de passe refusé.");
  }

  @Test
  void stopsASignInWhoseAccountIsDisabledBeforeTheSecondFactor() throws Exception {
    long alice = SiteVisitor.createAccount("alice", AccountRole.USER);
    visitor.get("/login");
    visitor.post("/login", SiteVisitor.form("username", "alice", "password", SiteVisitor.PASSWORD));
    visitor.get("/login/activate");
    String code = currentCodeOf(alice);

    application.getBean(AccountAdministration.class).disable(alice);

    assertSentTo(giveCode("/login/activate", code), 303, "/login?expired");
    assertThat(application.getBean(TotpRegistry.class).isActive(alice)).isFalse();
  }

  @Test
  void letsAnAdministratorDisableAndEnableAnAccount() throws Exception {
    long alice = SiteVisitor.createAccount("alice", AccountRole.USER);
    activateTotp();
    visitor.signIn();
    assertThat(visitor.get("/analyses").body()).contains("href=\"/accounts\"");
    HttpResponse<String> page = visitor.get("/accounts");
    assertThat(page.body()).contains("alice", "Jamais activé", "action=\"/accounts/" + alice + "/disable\"");
    assertThat(page.headers().firstValue("Cache-Control")).hasValue("no-store");

    assertSentTo(visitor.post("/accounts/" + alice + "/disable", ""), 303, "/accounts");
    assertThat(findAccount("alice").orElseThrow().disabled()).isTrue();
    assertThat(visitor.get("/accounts").body()).contains("Désactivé", "Réactiver");
    assertSentTo(visitor.post("/accounts/" + alice + "/enable", ""), 303, "/accounts");
    assertThat(findAccount("alice").orElseThrow().disabled()).isFalse();

    HttpResponse<String> last = visitor.post("/accounts/" + account + "/disable", "");
    assertThat(last.statusCode()).isEqualTo(409);
    assertThat(last.body()).contains("Le dernier administrateur actif reste actif.");
    assertThat(visitor.post("/accounts/999/disable", "").statusCode()).isEqualTo(404);
    assertThat(visitor.post("/accounts/abc/disable", "").statusCode()).isEqualTo(404);
    assertThat(visitor.post("/accounts/abc/enable", "").statusCode()).isEqualTo(404);
  }

  @Test
  void keepsTheAccountsFromAUserAndFromAStranger() throws Exception {
    long alice = SiteVisitor.createAccount("alice", AccountRole.USER);
    SiteVisitor.activateTotp(application.getBean(TotpRegistry.class), alice);
    assertSentTo(visitor.get("/accounts"), 302, "/login");
    visitor.signInAs("alice");

    assertThat(visitor.get("/analyses").body()).doesNotContain("href=\"/accounts\"");
    assertSentTo(visitor.get("/accounts"), 303, "/analyses");
    assertSentTo(visitor.post("/accounts/" + account + "/disable", ""), 303, "/analyses");
    assertThat(findAccount(SiteVisitor.NAME).orElseThrow().disabled()).isFalse();
  }

  @Test
  void signsOut() throws Exception {
    activateTotp();
    visitor.signIn();
    String session = visitor.cookie("GQS_SESSION");

    assertSentTo(visitor.post("/logout", ""), 302, "/login");

    try (SiteVisitor thief = new SiteVisitor(port())) {
      assertSentTo(thief.send(thief.request("/analyses").header("Cookie", "GQS_SESSION=" + session)), 302, "/login");
    }
  }

  @Test
  void letsARecoveryCodeInWhenTheTotpKeyIsLost() throws Exception {
    activateTotp();
    Files.delete(home.resolve(".gqs").resolve("totp.key"));

    visitor.signIn();

    assertThat(visitor.get("/analyses").statusCode()).isEqualTo(200);
  }

  @Test
  void hidesWhyTheAccountsCannotBeRead() throws Exception {
    visitor.get("/login");
    Files.writeString(home.resolve(".gqs").resolve("database.password"), "faux");

    HttpResponse<String> reply = givePassword(SiteVisitor.PASSWORD);

    assertThat(reply.statusCode()).isEqualTo(503);
    assertThat(reply.body()).contains("Comptes impossibles").doesNotContain("jdbc");
  }

  @Test
  void protectsTheSignInPages() throws Exception {
    HttpResponse<String> reply = visitor.get("/login");

    assertThat(reply.headers().firstValue("Content-Security-Policy").orElseThrow()).contains("default-src 'none'");
    assertThat(reply.headers().firstValue("Cache-Control")).hasValue("no-store");
    assertThat(reply.headers().firstValue("X-Frame-Options")).hasValue("DENY");
    assertThat(reply.headers().allValues("Set-Cookie")).singleElement().asString()
        .startsWith("GQS_CSRF=").contains("HttpOnly", "SameSite=Strict");
  }

  @Test
  void roundsTheWaitUpwards() {
    assertThat(LoginPages.shown(Duration.ZERO)).isEqualTo("1 s");
    assertThat(LoginPages.shown(Duration.ofMillis(1200))).isEqualTo("2 s");
    assertThat(LoginPages.shown(Duration.ofSeconds(61))).isEqualTo("2 min");
  }

  private void activateTotp() throws Exception {
    SiteVisitor.activateTotp(application.getBean(TotpRegistry.class), account);
  }

  /** Lit la page de connexion si besoin, puis envoie le mot de passe. */
  private HttpResponse<String> givePassword(String password) throws IOException, InterruptedException {
    return visitor.post("/login", SiteVisitor.form("username", SiteVisitor.NAME, "password", password));
  }

  private HttpResponse<String> signUp(String name, String password, String more)
      throws IOException, InterruptedException {
    return visitor.post("/signup",
        SiteVisitor.form("username", name, "password", password, "confirmation", password) + more);
  }

  private Optional<StoredAccount> findAccount(String name) {
    return application.getBean(AccountLookup.class).find(new Username(name));
  }

  private AccountRole storedRole(String name) {
    return findAccount(name).orElseThrow().role();
  }

  private HttpResponse<String> giveCode(String path, String code) throws IOException, InterruptedException {
    return visitor.post(path, SiteVisitor.form("code", code));
  }

  private String currentCodeOf(long account) throws Exception {
    StoredTotp pending = application.getBean(TotpRegistry.class).find(account).orElseThrow();
    return SiteVisitor.currentCode(pending.secret().bytes());
  }

  private static String secretOf(HttpResponse<String> page) {
    Matcher secret = SHOWN_SECRET.matcher(page.body());
    assertThat(secret.find()).as(page.body()).isTrue();
    return secret.group(1);
  }

  private static void assertSentTo(HttpResponse<String> reply, int status, String path) {
    assertThat(reply.statusCode()).as(reply.body()).isEqualTo(status);
    assertThat(reply.headers().firstValue("Location").orElseThrow()).endsWith(path);
  }

  private int port() {
    return ((WebServerApplicationContext) application).getWebServer().getPort();
  }
}
