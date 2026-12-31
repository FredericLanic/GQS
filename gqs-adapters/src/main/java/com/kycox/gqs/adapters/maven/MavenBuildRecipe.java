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
package com.kycox.gqs.adapters.maven;

import com.kycox.gqs.core.BuildRecipe;
import com.kycox.gqs.core.BuildResult;
import com.kycox.gqs.core.BuildStatus;
import com.kycox.gqs.core.BuildStep;
import com.kycox.gqs.core.NetworkAccess;
import com.kycox.gqs.core.ProjectDescription;
import com.kycox.gqs.core.SandboxSession;
import com.kycox.gqs.core.StepResult;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Projet Maven, avec l'image {@code infra/sandbox} : les dépendances sont téléchargées à travers le proxy,
 * puis le build et les tests tournent sans réseau.
 */
public final class MavenBuildRecipe implements BuildRecipe {

  private static final String SETTINGS = "/usr/share/gqs/settings.xml";
  private static final Duration STEP_TIMEOUT = Duration.ofMinutes(20);
  /** Certaines dépendances ne se révèlent qu'à l'exécution : au-delà, le build est en échec. */
  private static final int MAXIMUM_FETCHES = 3;
  /**
   * Des bibliothèques publiées sur Maven Central signent leurs jars pendant {@code verify} : le bac à sable n'a aucune
   * clé, et la signature ne dit rien de la qualité du projet.
   */
  private static final String NO_SIGNING = "-Dgpg.skip=true";

  /** Les caractères admis empêchent une sortie trompeuse d'ajouter autre chose qu'un artefact. */
  private static final Pattern MISSING_ARTIFACT = Pattern.compile(
      "artifact ([A-Za-z0-9_.-]+):([A-Za-z0-9_.-]+):jar:([A-Za-z0-9_.-]+) has not been downloaded");

  private static final String FETCH_SCRIPT = "mkdir -p /work/fetch && printf %s \"$1\" > /work/fetch/pom.xml"
      + " && mvn -B -ntp -s " + SETTINGS + " -f /work/fetch/pom.xml dependency:resolve";

  private static final String FETCH_POM = """
      <project>
        <modelVersion>4.0.0</modelVersion>
        <groupId>gqs</groupId>
        <artifactId>fetch</artifactId>
        <version>1</version>
        <dependencies>
          <dependency>
            <groupId>%s</groupId>
            <artifactId>%s</artifactId>
            <version>%s</version>
          </dependency>
        </dependencies>
      </project>
      """;

  @Override
  public BuildResult build(SandboxSession session, ProjectDescription project) {
    StepResult prepared = session.run(prepare(project));
    if (!prepared.succeeded()) {
      return result(prepared, BuildStatus.DEPENDENCIES_FAILED);
    }
    BuildStep verify = verify(project);
    StepResult verified = session.run(verify);
    // La page web nomme les étapes d'après cet ordre (D71) : un téléchargement ne suit qu'un build en échec.
    for (int fetches = 0; fetches < MAXIMUM_FETCHES && !verified.succeeded(); fetches++) {
      Optional<BuildStep> fetch = fetchOfTheMissingArtifact(verified);
      if (fetch.isEmpty()) {
        break;
      }
      StepResult fetched = session.run(fetch.get());
      if (!fetched.succeeded()) {
        return result(fetched, BuildStatus.DEPENDENCIES_FAILED);
      }
      verified = session.run(verify);
    }
    return result(verified, BuildStatus.BUILD_FAILED);
  }

  /**
   * {@code clean} est lancé ici aussi : sans cela, son plugin manquerait hors ligne. Sans test lancé, la mesure de
   * couverture est vide : le contrôle de couverture d'un projet lié à {@code verify} (comme celui de GQS) le
   * refuserait à tort. {@code jacoco.skip} le saute ici, mais le plugin est téléchargé quand même pour l'étape suivante,
   * qui lance les tests, hors ligne, avec son contrôle.
   */
  private static BuildStep prepare(ProjectDescription project) {
    return new BuildStep(
        mavenCommand(project, List.of("mvn", "-B", "-ntp", "-s", SETTINGS), "clean", "verify", "-DskipTests",
            "-Djacoco.skip=true"),
        NetworkAccess.DEPENDENCIES_ONLY, STEP_TIMEOUT);
  }

  private static BuildStep verify(ProjectDescription project) {
    return new BuildStep(
        mavenCommand(project, List.of("env", "npm_config_offline=true", "mvn", "-B", "-ntp", "-o"), "clean", "verify"),
        NetworkAccess.NONE, STEP_TIMEOUT);
  }

  /** Les profils du projet sont un seul argument : {@code ProjectDescription} n'en admet que des noms sûrs. */
  private static List<String> mavenCommand(ProjectDescription project, List<String> start, String... goals) {
    List<String> command = new ArrayList<>(start);
    if (!project.mavenProfiles().isEmpty()) {
      command.add("-P" + String.join(",", project.mavenProfiles()));
    }
    command.add(NO_SIGNING);
    command.addAll(List.of(goals));
    return command;
  }

  private static Optional<BuildStep> fetchOfTheMissingArtifact(StepResult failed) {
    Matcher missing = MISSING_ARTIFACT.matcher(failed.output());
    if (failed.timedOut() || !missing.find()) {
      return Optional.empty();
    }
    String pom = FETCH_POM.formatted(missing.group(1), missing.group(2), missing.group(3));
    return Optional.of(new BuildStep(
        List.of("sh", "-c", FETCH_SCRIPT, "sh", pom), NetworkAccess.DEPENDENCIES_ONLY, STEP_TIMEOUT));
  }

  private static BuildResult result(StepResult last, BuildStatus failure) {
    BuildStatus status = last.succeeded() ? BuildStatus.SUCCEEDED : failure;
    return new BuildResult(last.timedOut() ? BuildStatus.TIMED_OUT : status, last.output());
  }
}
