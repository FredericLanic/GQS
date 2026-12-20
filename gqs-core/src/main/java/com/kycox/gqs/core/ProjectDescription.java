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

import java.util.List;
import java.util.regex.Pattern;

/**
 * Ce que GQS a compris du projet : un projet Maven, le Java qui le construit et les profils Maven à activer.
 *
 * @param javaSource d'où vient le choix du Java
 * @param mavenProfiles identifiants de profils, dans l'ordre du fichier {@code gqs.yml}
 */
public record ProjectDescription(JavaRuntime java, DetectionSource javaSource, List<String> mavenProfiles) {

  /** Les caractères admis écartent tout ce qui ressemblerait à une option de Maven. */
  private static final Pattern PROFILE = Pattern.compile("[A-Za-z0-9_][A-Za-z0-9_.-]*");

  public ProjectDescription {
    mavenProfiles = List.copyOf(mavenProfiles);
    for (String profile : mavenProfiles) {
      if (!PROFILE.matcher(profile).matches()) {
        throw new InvalidProjectConfigurationException("Profil Maven refusé : « " + profile + " ».");
      }
    }
  }
}
