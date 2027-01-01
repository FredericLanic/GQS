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

import com.kycox.gqs.adapters.account.PostgresAccountRegistry;
import com.kycox.gqs.adapters.database.DatabaseSettings;
import com.kycox.gqs.adapters.password.Argon2PasswordHasher;
import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.CreateAccount;
import com.kycox.gqs.core.Password;
import com.kycox.gqs.core.Username;
import com.kycox.gqs.core.totp.TotpRegistry;
import com.kycox.gqs.core.totp.TotpSecret;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Un navigateur de test : il garde ses cookies et renvoie le jeton anti-CSRF des formulaires qu'il a lus. */
final class SiteVisitor implements AutoCloseable {

  static final String NAME = "admin";
  static final String PASSWORD = "un mot de passe à é";
  static final TotpSecret SECRET = new TotpSecret("12345678901234567890123456789012".getBytes(StandardCharsets.US_ASCII));
  static final String RECOVERY_CODE = "ABCD-EFGH-2345-67AB";
  static final String OTHER_RECOVERY_CODE = "BCDE-FGHA-3456-72BC";
  private static final Pattern CSRF = Pattern.compile("name=\"_csrf\" value=\"([^\"]+)\"");

  private final CookieManager cookies = new CookieManager();
  private final HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build();
  private final int port;
  private String csrf = "";

  SiteVisitor(int port) {
    this.port = port;
  }

  /** Le compte administrateur, comme créé par {@code gqs create-admin} ; son numéro. */
  static long createAccount() {
    return createAccount(NAME, AccountRole.ADMIN);
  }

  /** Un compte au même mot de passe. */
  static long createAccount(String name, AccountRole role) {
    CreateAccount creation =
        new CreateAccount(new Argon2PasswordHasher(), new PostgresAccountRegistry(DatabaseSettings.local()));
    try (Password password = new Password(PASSWORD.toCharArray())) {
      return creation.create(new Username(name), password, role);
    }
  }

  /** Un TOTP déjà actif, avec deux codes de secours connus. */
  static void activateTotp(TotpRegistry totps, long account) throws GeneralSecurityException {
    totps.savePending(account, SECRET);
    long version = totps.find(account).orElseThrow().version();
    totps.activate(account, version, 0, List.of(hash(RECOVERY_CODE), hash(OTHER_RECOVERY_CODE)));
  }

  /** Le code du moment, calculé comme le fait l'application du téléphone (RFC 6238). */
  static String currentCode(byte[] secret) throws GeneralSecurityException {
    Mac mac = Mac.getInstance("HmacSHA256");
    mac.init(new SecretKeySpec(secret, "HmacSHA256"));
    byte[] digest = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(Instant.now().getEpochSecond() / 30).array());
    int value = ByteBuffer.wrap(digest, digest[digest.length - 1] & 0x0F, Integer.BYTES).getInt() & 0x7FFFFFFF;
    return String.format(java.util.Locale.ROOT, "%06d", value % 1_000_000);
  }

  private static String hash(String recoveryCode) throws GeneralSecurityException {
    byte[] digits = recoveryCode.replace("-", "").getBytes(StandardCharsets.US_ASCII);
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(digits));
  }

  /** Les deux facteurs, d'un compte dont le TOTP est actif. */
  void signIn() throws IOException, InterruptedException {
    signInAs(NAME);
  }

  void signInAs(String name) throws IOException, InterruptedException {
    get("/login");
    post("/login", form("username", name, "password", PASSWORD));
    get("/login/code");
    post("/login/code", form("code", RECOVERY_CODE));
    get("/analyses");
  }

  HttpRequest.Builder request(String path) {
    return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
  }

  /** Comme un navigateur : il préfère le HTML, et accepte le reste. */
  HttpResponse<String> get(String path) throws IOException, InterruptedException {
    return send(request(path).header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8"));
  }

  /** Comme un navigateur : il donne toujours l'origine d'un formulaire. */
  HttpResponse<String> post(String path, String form) throws IOException, InterruptedException {
    return send(formRequest(path, form).header("Origin", "http://127.0.0.1:" + port));
  }

  /** Un formulaire avec le jeton anti-CSRF, sans son origine. */
  HttpRequest.Builder formRequest(String path, String form) {
    String body = form + (form.isEmpty() ? "" : "&") + "_csrf=" + csrf;
    return request(path)
        .header("Content-Type", "application/x-www-form-urlencoded")
        .POST(HttpRequest.BodyPublishers.ofString(body));
  }

  HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
    HttpResponse<String> reply = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    Matcher token = CSRF.matcher(reply.body());
    if (token.find()) {
      csrf = token.group(1);
    }
    return reply;
  }

  /** La valeur d'un cookie, ou une chaîne vide. */
  String cookie(String name) {
    return cookies.getCookieStore().getCookies().stream()
        .filter(cookie -> cookie.getName().equals(name))
        .map(java.net.HttpCookie::getValue)
        .findFirst()
        .orElse("");
  }

  /** Des champs et leurs valeurs, codés comme par un formulaire. */
  static String form(String... fieldsAndValues) {
    StringBuilder form = new StringBuilder();
    for (int i = 0; i < fieldsAndValues.length; i += 2) {
      form.append(form.isEmpty() ? "" : "&")
          .append(fieldsAndValues[i])
          .append('=')
          .append(URLEncoder.encode(fieldsAndValues[i + 1], StandardCharsets.UTF_8));
    }
    return form.toString();
  }

  @Override
  public void close() {
    client.close();
  }
}
