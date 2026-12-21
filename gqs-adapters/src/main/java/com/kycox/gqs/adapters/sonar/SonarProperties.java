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

import com.kycox.gqs.core.AnalysisRequest;
import com.kycox.gqs.core.RepositoryUrl;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Tout ce qu'on dit au scanner. Les propriétés sont données en ligne de commande, qui passe avant tout fichier :
 * ni un {@code sonar-project.properties} du dépôt, ni un {@code pom.xml} ne peut en changer une. Aucune ne contient de
 * valeur venue du dépôt, sauf son nom et le commit. Le jeton n'y est pas : il passe par l'environnement du conteneur.
 */
final class SonarProperties {

  /** Où le volume des sources d'origine est monté dans le conteneur du scanner. */
  static final String SOURCES = "/scan/src";
  /** Où le volume du build est monté, en lecture seule. */
  static final String BUILD = "/build";
  /** Un fichier de propriétés vide, qui prend la place de celui du dépôt. */
  static final String NO_SETTINGS = "/scan/empty.properties";
  /** Le {@code tsconfig.json} de GQS, écrit à côté des sources : celui du dépôt n'est jamais lu. */
  static final String TSCONFIG = "/scan/tsconfig.gqs.json";
  /**
   * Les rapports de couverture TypeScript du build, nettoyés et mis bout à bout par la préparation : les chemins y sont
   * relatifs au dossier des sources, ceux de Vitest le sont à leur module.
   */
  static final String LCOV = "/scan/lcov.info";
  /** Le seul Node lancé par le scanner : celui de l'image, jamais celui que le build a installé. */
  static final String NODE = "/usr/bin/node";
  private static final int NODE_MEMORY_MEGABYTES = 2048;
  private static final List<String> TEST_FILES = List.of(
      "**/*.test.ts", "**/*.test.tsx", "**/*.spec.ts", "**/*.spec.tsx", "**/__tests__/**", "**/testing/**");

  private SonarProperties() {
  }

  /** Un projet par dépôt, en minuscules (GitHub ne distingue pas la casse) : {@code gqs:auteur:depot}. */
  static String projectKey(RepositoryUrl repository) {
    return "gqs:" + repository.owner().toLowerCase(Locale.ROOT) + ":" + repository.name().toLowerCase(Locale.ROOT);
  }

  static List<String> arguments(AnalysisRequest request, String hostUrl) {
    List<String> web = request.webModules();
    // Seuls les dossiers Maven de code et de tests, en Java, et le TypeScript des modules web : GQS juge du Java Maven.
    // Le reste du dépôt (documentation, vieux code de référence) n'a ni classes ni rapport de couverture, et le dépôt
    // l'exclut souvent lui-même par ses propres réglages, que GQS ne lit pas.
    List<String> inclusions = new ArrayList<>(List.of("**/src/main/java/**/*.java"));
    List<String> testInclusions = new ArrayList<>(List.of("**/src/test/java/**/*.java"));
    List<String> exclusions = new ArrayList<>(List.of("**/src/test/**"));
    for (String module : web) {
      inclusions.add(under(module, "src/**/*.ts"));
      inclusions.add(under(module, "src/**/*.tsx"));
      for (String test : TEST_FILES) {
        testInclusions.add(under(module, test));
        exclusions.add(under(module, test));
      }
    }
    List<String> arguments = new ArrayList<>(List.of(
        "-Dproject.settings=" + NO_SETTINGS,
        "-Dsonar.host.url=" + hostUrl,
        "-Dsonar.projectKey=" + projectKey(request.repository()),
        "-Dsonar.projectName=" + request.repository(),
        "-Dsonar.projectVersion=" + request.commit().value(),
        "-Dsonar.sourceEncoding=UTF-8",
        "-Dsonar.projectBaseDir=" + SOURCES,
        "-Dsonar.sources=.",
        "-Dsonar.tests=.",
        "-Dsonar.inclusions=" + String.join(",", inclusions),
        "-Dsonar.test.inclusions=" + String.join(",", testInclusions),
        "-Dsonar.exclusions=" + String.join(",", exclusions),
        "-Dsonar.java.binaries=" + BUILD + "/src/**/target/classes",
        "-Dsonar.java.test.binaries=" + BUILD + "/src/**/target/test-classes",
        "-Dsonar.java.libraries=" + BUILD + "/home/.m2/repository/**/*.jar",
        "-Dsonar.coverage.jacoco.xmlReportPaths=" + BUILD + "/src/**/target/site/jacoco*/jacoco*.xml",
        // Le dépôt n'a pas son historique : D2 juge tout le code, pas le « nouveau code ».
        "-Dsonar.scm.disabled=true",
        // Le calcul est attendu par GQS, avec son propre délai.
        "-Dsonar.qualitygate.wait=false"));
    if (!web.isEmpty()) {
      arguments.addAll(typeScriptArguments());
    }
    return arguments;
  }

  private static List<String> typeScriptArguments() {
    return List.of(
        "-Dsonar.nodejs.executable=" + NODE,
        "-Dsonar.javascript.node.maxspace=" + NODE_MEMORY_MEGABYTES,
        "-Dsonar.typescript.tsconfigPaths=" + TSCONFIG,
        "-Dsonar.javascript.lcov.reportPaths=" + LCOV);
  }

  /**
   * Le {@code tsconfig.json} de GQS : il ne regarde que le {@code src} des modules web, avec des réglages sûrs et
   * usuels. Les noms de modules ont été contrôlés par {@code ProjectDescription}.
   */
  static String tsconfigJson(List<String> web) {
    // Le fichier est écrit dans /scan, les sources sont dans /scan/src : les chemins sont relatifs à /scan.
    String include = web.stream()
        .map(module -> "\"src/" + under(module, "src/**/*") + "\"")
        .collect(Collectors.joining(", "));
    return "{\"compilerOptions\": {\"target\": \"es2023\", \"lib\": [\"es2023\", \"dom\"], \"module\": \"esnext\","
        + " \"moduleResolution\": \"bundler\", \"strict\": true, \"noEmit\": true, \"skipLibCheck\": true,"
        + " \"types\": []}, \"include\": [" + include + "]}";
  }

  /** Le motif sous un module web ; {@code .} est la racine. */
  private static String under(String module, String pattern) {
    return module.equals(".") ? pattern : module + "/" + pattern;
  }
}
