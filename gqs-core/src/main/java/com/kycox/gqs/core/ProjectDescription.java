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
package com.kycox.gqs.core;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Ce que GQS a compris du projet : un projet Maven, le Java qui le construit, les profils Maven à activer et ses
 * modules web.
 *
 * @param javaSource d'où vient le choix du Java
 * @param mavenProfiles identifiants de profils, dans l'ordre du fichier {@code gqs.yml}
 * @param webModules dossiers des modules Maven qui contiennent du TypeScript, relatifs à la racine ({@code .} : la
 *     racine elle-même) ; seuls des noms sûrs sont admis, car ils finissent dans les propriétés du scanner Sonar
 */
public record ProjectDescription(JavaRuntime java, DetectionSource javaSource, List<String> mavenProfiles,
    List<String> webModules) {

  /** Les caractères admis écartent tout ce qui ressemblerait à une option de Maven. */
  private static final Pattern PROFILE = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_.-]*");

  /** Un segment de chemin : il ne commence pas par un point, donc ni {@code ..} ni option. */
  private static final Pattern WEB_SEGMENT = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_.-]*");

  public ProjectDescription {
    mavenProfiles = List.copyOf(mavenProfiles);
    for (String profile : mavenProfiles) {
      if (!PROFILE.matcher(profile).matches()) {
        throw new InvalidProjectConfigurationException("Profil Maven refusé : « " + profile + " ».");
      }
    }
    webModules = List.copyOf(webModules);
    webModules.forEach(ProjectDescription::requireSafeWebModule);
  }

  /** Dit si un nom de module web est sûr, sans lever d'exception. */
  public static boolean isSafeWebModule(String module) {
    return module.equals(".") || Arrays.stream(module.split("/", -1)).allMatch(
        segment -> WEB_SEGMENT.matcher(segment).matches());
  }

  /** Refuse un nom de module web qui n'est pas sûr : il finirait dans les propriétés et les arguments du scanner. */
  public static void requireSafeWebModule(String module) {
    if (!isSafeWebModule(module)) {
      throw new InvalidProjectConfigurationException("Module web refusé : « " + module + " ».");
    }
  }

  /** Un projet sans module web. */
  public ProjectDescription(JavaRuntime java, DetectionSource javaSource, List<String> mavenProfiles) {
    this(java, javaSource, mavenProfiles, List.of());
  }

  /** Le même projet, avec ses modules web. */
  public ProjectDescription withWebModules(List<String> modules) {
    return new ProjectDescription(java, javaSource, mavenProfiles, modules);
  }
}
