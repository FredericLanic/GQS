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
import java.util.ArrayList;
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
    PomReader.Scan scan = pomReader.scan(files);
    ProjectDescription project = config.java().isPresent()
        ? description(config.java(), DetectionSource.GQS_YML, config)
        : fromPom(scan.java(), config);
    return project.withWebModules(webModules(files, scan.moduleDirectories()));
  }

  private static ProjectDescription fromPom(OptionalInt java, GqsConfig config) {
    return java.isPresent()
        ? description(java, DetectionSource.POM, config)
        : new ProjectDescription(JavaRuntime.DEFAULT, DetectionSource.DEFAULT, config.mavenProfiles());
  }

  /**
   * Un module web est un module Maven qui a un {@code package.json} et un {@code tsconfig.json}. Seule leur présence
   * compte : aucun des deux n'est lu. Un nom de dossier qui n'est pas sûr est laissé de côté, le TypeScript de ce
   * module ne sera alors pas jugé.
   */
  private static List<String> webModules(ProjectFiles files, List<String> moduleDirectories) {
    List<String> modules = new ArrayList<>();
    for (String directory : moduleDirectories) {
      String prefix = directory.isEmpty() ? "" : directory + "/";
      if (files.exists(prefix + "package.json") && files.exists(prefix + "tsconfig.json")) {
        modules.add(directory.isEmpty() ? "." : directory);
      }
    }
    return modules.stream().filter(ProjectDescription::isSafeWebModule).toList();
  }

  private static ProjectDescription description(OptionalInt java, DetectionSource source, GqsConfig config) {
    return new ProjectDescription(JavaRuntime.forRequired(java.getAsInt()), source, config.mavenProfiles());
  }
}
