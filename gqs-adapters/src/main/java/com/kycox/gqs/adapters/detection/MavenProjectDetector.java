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
package com.kycox.gqs.adapters.detection;

import com.kycox.gqs.core.DetectionSource;
import com.kycox.gqs.core.JavaRuntime;
import com.kycox.gqs.core.ProjectDescription;
import com.kycox.gqs.core.ProjectDetector;
import com.kycox.gqs.core.UnsupportedProjectException;
import java.nio.file.Path;
import java.util.List;
import java.util.OptionalInt;

/**
 * Reconnaît un projet Maven. Le Java vient du {@code gqs.yml} s'il y en a un, sinon du {@code pom.xml}, sinon du
 * choix par défaut. Rien du projet n'est exécuté.
 */
public final class MavenProjectDetector implements ProjectDetector {

  private static final List<String> GRADLE_FILES =
      List.of("build.gradle", "build.gradle.kts", "settings.gradle", "settings.gradle.kts");

  private final GqsConfigReader configReader = new GqsConfigReader();
  private final PomReader pomReader = new PomReader();

  @Override
  public ProjectDescription detect(Path sources) {
    ProjectFiles files = new ProjectFiles(sources);
    if (!files.exists("pom.xml")) {
      throw new UnsupportedProjectException(GRADLE_FILES.stream().anyMatch(files::exists)
          ? "Projet Gradle : seuls les projets Maven (pom.xml à la racine) sont pris en charge."
          : "Aucun pom.xml à la racine : seuls les projets Maven sont pris en charge.");
    }
    GqsConfig config = configReader.read(files);
    if (config.java().isPresent()) {
      return description(config.java(), DetectionSource.GQS_YML, config);
    }
    OptionalInt fromPom = pomReader.requiredJava(files);
    return fromPom.isPresent()
        ? description(fromPom, DetectionSource.POM, config)
        : new ProjectDescription(JavaRuntime.DEFAULT, DetectionSource.DEFAULT, config.mavenProfiles());
  }

  private static ProjectDescription description(OptionalInt java, DetectionSource source, GqsConfig config) {
    return new ProjectDescription(JavaRuntime.forRequired(java.getAsInt()), source, config.mavenProfiles());
  }
}
