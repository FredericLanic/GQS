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
import java.util.List;
import java.util.Locale;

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

  private SonarProperties() {
  }

  /** Un projet par dépôt, en minuscules (GitHub ne distingue pas la casse) : {@code gqs:auteur:depot}. */
  static String projectKey(RepositoryUrl repository) {
    return "gqs:" + repository.owner().toLowerCase(Locale.ROOT) + ":" + repository.name().toLowerCase(Locale.ROOT);
  }

  static List<String> arguments(AnalysisRequest request, String hostUrl) {
    return List.of(
        "-Dproject.settings=" + NO_SETTINGS,
        "-Dsonar.host.url=" + hostUrl,
        "-Dsonar.projectKey=" + projectKey(request.repository()),
        "-Dsonar.projectName=" + request.repository(),
        "-Dsonar.projectVersion=" + request.commit().value(),
        "-Dsonar.sourceEncoding=UTF-8",
        "-Dsonar.projectBaseDir=" + SOURCES,
        // Seuls les dossiers Maven de code et de tests, en Java : GQS juge du Java Maven. Le reste du dépôt (TypeScript,
        // documentation, vieux code de référence) n'a ni classes ni rapport de couverture, et le dépôt exclut souvent
        // lui-même ces fichiers par ses propres réglages, que GQS ne lit pas.
        "-Dsonar.sources=.",
        "-Dsonar.tests=.",
        "-Dsonar.inclusions=**/src/main/java/**/*.java",
        "-Dsonar.test.inclusions=**/src/test/java/**/*.java",
        "-Dsonar.exclusions=**/src/test/**",
        "-Dsonar.java.binaries=" + BUILD + "/src/**/target/classes",
        "-Dsonar.java.test.binaries=" + BUILD + "/src/**/target/test-classes",
        "-Dsonar.java.libraries=" + BUILD + "/home/.m2/repository/**/*.jar",
        "-Dsonar.coverage.jacoco.xmlReportPaths=" + BUILD + "/src/**/target/site/jacoco*/jacoco*.xml",
        // Le dépôt n'a pas son historique : D2 juge tout le code, pas le « nouveau code ».
        "-Dsonar.scm.disabled=true",
        // Le calcul est attendu par GQS, avec son propre délai.
        "-Dsonar.qualitygate.wait=false");
  }
}
