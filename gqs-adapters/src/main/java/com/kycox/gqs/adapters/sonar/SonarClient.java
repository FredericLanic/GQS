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

import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.CoverageCounts;
import com.kycox.gqs.core.GateCondition;
import com.kycox.gqs.core.GateStatus;
import com.kycox.gqs.core.QualityMeasures;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.Rating;
import com.kycox.gqs.core.RepositoryAnalysisException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * L'API web de SonarQube : état du serveur, fin du calcul d'une analyse, barrière qualité et mesures.
 * Le serveur est local et de confiance, mais ses réponses contiennent des noms venus du dépôt jugé : la taille lue
 * est limitée et seuls les champs attendus sont gardés.
 */
public final class SonarClient {

  private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);
  private static final int MAXIMUM_BODY = 4 * 1024 * 1024;

  private static final List<String> WANTED_METRICS = List.of("coverage", "duplicated_lines_density", "ncloc", "bugs",
      "vulnerabilities", "security_hotspots", "software_quality_reliability_rating", "reliability_rating",
      "software_quality_security_rating", "security_rating", "software_quality_maintainability_rating", "sqale_rating",
      "ncloc_language_distribution");

  private static final List<String> COVERAGE_COUNTS = List.of("lines_to_cover", "uncovered_lines", "conditions_to_cover",
      "uncovered_conditions");
  private static final int FILES_PER_PAGE = 500;
  /**
   * Sonar ne rend jamais plus de 10 000 résultats par liste (pages × taille). Au-delà, la couverture par langage
   * n'est pas lue : une somme partielle serait fausse.
   */
  private static final int MAXIMUM_PAGES = 20;

  private final URI baseUrl;
  private final String authorization;
  private final Duration pollInterval;
  private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
  private final JsonMapper json = JsonMapper.builder().build();

  /**
   * @param baseUrl adresse du serveur, par exemple {@code http://localhost:9000}
   * @param pollInterval pause entre deux questions pendant l'attente du calcul
   */
  public SonarClient(URI baseUrl, SonarToken token, Duration pollInterval) {
    this.baseUrl = baseUrl;
    this.authorization = "Basic "
        + Base64.getEncoder().encodeToString((token.value() + ":").getBytes(StandardCharsets.UTF_8));
    this.pollInterval = pollInterval;
  }

  /** @throws AnalysisException serveur injoignable ou pas prêt, ou jeton refusé */
  public void checkReady() {
    JsonNode status = get("/api/system/status");
    if (!"UP".equals(status.path("status").asString())) {
      throw new AnalysisException("Sonar n'est pas prêt (état : " + status.path("status").asString("inconnu")
          + "). Démarrez-le : infra/sonar/demarrer-sonar.ps1 (ou .sh) et attendez qu'il réponde.");
    }
    if (!get("/api/authentication/validate").path("valid").asBoolean(false)) {
      throw new AnalysisException("Jeton Sonar refusé : vérifiez la variable " + SonarToken.VARIABLE + ".");
    }
  }

  /**
   * L'identifiant du dernier calcul de ce projet, ou vide si Sonar ne le connaît pas encore. À lire avant l'analyse :
   * aucune horloge n'est comparée, celle de Sonar et celle du poste pouvant différer.
   */
  public String latestTask(String projectKey) {
    return find("/api/ce/component?component=" + encode(projectKey))
        .map(task -> task.path("current").path("id").asString("")).orElse("");
  }

  /**
   * Attend que Sonar ait fini de calculer une analyse plus récente que {@code previousTask}.
   *
   * @throws AnalysisException le calcul a échoué, ou n'a pas fini dans le temps donné
   */
  public void awaitAnalysis(String projectKey, String previousTask, Duration timeout) {
    Instant deadline = Instant.now().plus(timeout);
    while (true) {
      Optional<JsonNode> task = find("/api/ce/component?component=" + encode(projectKey));
      if (task.isPresent() && task.get().path("queue").isEmpty()) {
        JsonNode current = task.get().path("current");
        String id = current.path("id").asString("");
        String status = current.path("status").asString("");
        if (!id.isEmpty() && !id.equals(previousTask)) {
          if ("SUCCESS".equals(status)) {
            return;
          }
          if ("FAILED".equals(status)) {
            throw new RepositoryAnalysisException("Sonar n'a pas pu calculer l'analyse (état : FAILED).");
          }
          if ("CANCELED".equals(status)) {
            throw new AnalysisException("Le calcul de l'analyse a été annulé dans Sonar (état : CANCELED).");
          }
        }
      }
      if (Instant.now().isAfter(deadline)) {
        throw new AnalysisException("Sonar n'a pas fini de calculer l'analyse en " + timeout.toMinutes() + " minutes.");
      }
      pause();
    }
  }


  /**
   * @throws RepositoryAnalysisException les mesures de ce projet sont impossibles, ou trop longues à lire
   * @throws AnalysisException le projet n'a pas de barrière, ou Sonar ne répond pas comme prévu
   */
  public QualityReport report(String projectKey) {
    JsonNode gate = ofProject(() -> get("/api/qualitygates/project_status?projectKey=" + encode(projectKey)))
        .path("projectStatus");
    GateStatus status = switch (gate.path("status").asString("")) {
      case "OK" -> GateStatus.PASSED;
      case "ERROR" -> GateStatus.FAILED;
      default -> throw new AnalysisException("Le projet n'a pas de barrière qualité évaluée (état : "
          + gate.path("status").asString("absent") + ").");
    };
    List<GateCondition> conditions = new ArrayList<>();
    for (JsonNode condition : gate.path("conditions")) {
      conditions.add(new GateCondition(condition.path("metricKey").asString(""),
          !"ERROR".equals(condition.path("status").asString("")), condition.path("actualValue").asString(""),
          condition.path("errorThreshold").asString("")));
    }
    return new QualityReport(status, conditions, measures(projectKey), dashboard(projectKey));
  }

  private QualityMeasures measures(String projectKey) {
    Set<String> existing = new HashSet<>();
    for (JsonNode metric : get("/api/metrics/search?ps=500").path("metrics")) {
      existing.add(metric.path("key").asString(""));
    }
    List<String> asked = WANTED_METRICS.stream().filter(existing::contains).toList();
    Map<String, String> values = new HashMap<>();
    if (!asked.isEmpty()) {
      JsonNode component = ofProject(() -> get("/api/measures/component?component=" + encode(projectKey)
          + "&metricKeys=" + String.join(",", asked))).path("component");
      for (JsonNode measure : component.path("measures")) {
        values.put(measure.path("metric").asString(""), measure.path("value").asString(""));
      }
    }
    try {
      return new QualityMeasures(number(values, "coverage"), number(values, "duplicated_lines_density").orElse(0.0),
          whole(values, "ncloc"), whole(values, "bugs"), whole(values, "vulnerabilities"),
          whole(values, "security_hotspots"),
          rating(values, "software_quality_reliability_rating", "reliability_rating"),
          rating(values, "software_quality_security_rating", "security_rating"),
          rating(values, "software_quality_maintainability_rating", "sqale_rating"),
          languages(values.get("ncloc_language_distribution")), coverageByLanguage(projectKey));
    } catch (IllegalArgumentException e) {
      throw new RepositoryAnalysisException("Mesures de Sonar inattendues : " + e.getMessage(), e);
    }
  }

  /**
   * La couverture de chaque langage, sommée fichier par fichier comme le fait Sonar : lignes et conditions à couvrir
   * et non couvertes. Vide si Sonar ne connaît pas la liste, si une page manque ou si le projet a trop de fichiers
   * pour tout lire : une somme partielle ne serait pas une couverture.
   */
  private Map<String, CoverageCounts> coverageByLanguage(String projectKey) {
    Map<String, CoverageCounts> counts = new LinkedHashMap<>();
    int read = 0;
    for (int page = 1; page <= MAXIMUM_PAGES; page++) {
      String path = "/api/measures/component_tree?component=" + encode(projectKey) + "&metricKeys="
          + String.join(",", COVERAGE_COUNTS) + "&qualifiers=FIL&strategy=leaves&ps=" + FILES_PER_PAGE + "&p=" + page;
      Optional<JsonNode> answer = ofProject(() -> find(path));
      if (answer.isEmpty()) {
        return Map.of();
      }
      for (JsonNode file : answer.get().path("components")) {
        addFile(counts, file);
        read++;
      }
      if (read >= answer.get().path("paging").path("total").asInt(0)) {
        return counts;
      }
      if (answer.get().path("components").isEmpty()) {
        return Map.of();
      }
    }
    return Map.of();
  }

  private static void addFile(Map<String, CoverageCounts> counts, JsonNode file) {
    String language = file.path("language").asString("");
    if (!language.matches("[a-z0-9]{1,20}")) {
      return;
    }
    Map<String, String> values = new HashMap<>();
    for (JsonNode measure : file.path("measures")) {
      values.put(measure.path("metric").asString(""), measure.path("value").asString(""));
    }
    if (!values.containsKey("lines_to_cover") && !values.containsKey("conditions_to_cover")) {
      return;
    }
    CoverageCounts fileCounts = new CoverageCounts(
        count(values, "lines_to_cover") + count(values, "conditions_to_cover"),
        count(values, "uncovered_lines") + count(values, "uncovered_conditions"));
    counts.merge(language, fileCounts, CoverageCounts::plus);
  }

  /** Un compte entier, 0 s'il manque ; une valeur qui n'est pas un entier est refusée (le rapport vient d'un inconnu). */
  private static long count(Map<String, String> values, String metric) {
    String value = values.get(metric);
    if (value == null || value.isEmpty()) {
      return 0;
    }
    if (!value.matches("\\d{1,9}")) {
      throw new IllegalArgumentException("Mesure illisible : " + metric);
    }
    return Long.parseLong(value);
  }

  private static Optional<Double> number(Map<String, String> values, String metric) {
    String value = values.get(metric);
    if (value == null || value.isBlank()) {
      return Optional.empty();
    }
    try {
      return Optional.of(Double.parseDouble(value));
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException("Mesure illisible : " + metric, e);
    }
  }

  /** « java=15354;ts=2100 » : les langages, les plus nombreux d'abord. Un morceau illisible est ignoré. */
  private static Map<String, Integer> languages(String distribution) {
    Map<String, Integer> lines = new HashMap<>();
    if (distribution != null) {
      for (String part : distribution.split(";")) {
        String[] pair = part.split("=");
        if (pair.length == 2 && !pair[0].isBlank() && pair[1].matches("\\d{1,9}")) {
          lines.put(pair[0].strip(), Integer.parseInt(pair[1]));
        }
      }
    }
    Map<String, Integer> sorted = new LinkedHashMap<>();
    lines.entrySet().stream()
        .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
        .forEach(entry -> sorted.put(entry.getKey(), entry.getValue()));
    return sorted;
  }

  private static int whole(Map<String, String> values, String metric) {
    return number(values, metric).map(Double::intValue).orElse(0);
  }

  /** Une note absente est la pire : l'absence ne doit jamais passer pour un A. */
  private static Rating rating(Map<String, String> values, String modern, String classic) {
    Optional<Double> score = number(values, modern).or(() -> number(values, classic));
    return score.map(value -> Rating.fromScore(value.intValue())).orElse(Rating.E);
  }

  private String dashboard(String projectKey) {
    return baseUrl.resolve("/dashboard?id=" + encode(projectKey)).toString();
  }

  private static String encode(String text) {
    return URLEncoder.encode(text, StandardCharsets.UTF_8);
  }

  /** Une réponse qui décrit le projet jugé : si elle est trop grande, c'est lui qui est en cause, pas Sonar. */
  private static <T> T ofProject(Supplier<T> answer) {
    try {
      return answer.get();
    } catch (OversizedAnswerException e) {
      throw new RepositoryAnalysisException("Mesures de Sonar trop longues à lire pour ce projet.", e);
    }
  }

  private JsonNode get(String path) {
    return find(path).orElseThrow(
        () -> new AnalysisException("Sonar ne connaît pas " + path.substring(0, path.indexOf('?') < 0 ? path.length() : path.indexOf('?')) + "."));
  }

  /** Vide quand Sonar répond « introuvable » (404). */
  private Optional<JsonNode> find(String path) {
    HttpRequest request = HttpRequest.newBuilder(baseUrl.resolve(path)).timeout(REQUEST_TIMEOUT)
        .header("Authorization", authorization).GET().build();
    try {
      HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
      String body = read(response.body());
      if (response.statusCode() == 401 || response.statusCode() == 403) {
        throw new AnalysisException("Jeton Sonar refusé (code " + response.statusCode() + ") : vérifiez la variable "
            + SonarToken.VARIABLE + " et les droits du compte.");
      }
      if (response.statusCode() == 404) {
        return Optional.empty();
      }
      if (response.statusCode() != 200) {
        throw new AnalysisException("Sonar a répondu par le code " + response.statusCode() + " à " + path + ".");
      }
      return Optional.of(json.readTree(body));
    } catch (IOException e) {
      throw new AnalysisException("Sonar est injoignable à " + baseUrl + " : démarrez-le avec infra/sonar/demarrer-sonar.", e);
    } catch (JacksonException e) {
      throw new AnalysisException("Réponse de Sonar illisible.", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AnalysisException("Analyse interrompue.", e);
    }
  }

  private static String read(InputStream body) throws IOException {
    try (body) {
      byte[] bytes = body.readNBytes(MAXIMUM_BODY + 1);
      if (bytes.length > MAXIMUM_BODY) {
        throw new OversizedAnswerException();
      }
      return new String(bytes, StandardCharsets.UTF_8);
    }
  }

  private void pause() {
    try {
      Thread.sleep(pollInterval);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new AnalysisException("Analyse interrompue.", e);
    }
  }

  private static final class OversizedAnswerException extends AnalysisException {

    private OversizedAnswerException() {
      super("Réponse de Sonar trop grande.");
    }
  }
}
