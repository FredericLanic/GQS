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

import java.util.Map;
import java.util.Optional;

/**
 * Le jeton Sonar. Il ne s'écrit jamais : ni dans un message d'erreur, ni dans un journal, ni dans une ligne de commande.
 * Seul le conteneur de confiance et le client de l'API Sonar le reçoivent ; le bac à sable ne le voit jamais.
 */
public record SonarToken(String value) {

  /** Le nom de la variable d'environnement de GQS qui le porte. */
  public static final String VARIABLE = "GQS_SONAR_TOKEN";

  public SonarToken {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException("Jeton Sonar vide.");
    }
  }

  public static Optional<SonarToken> fromEnvironment(Map<String, String> environment) {
    String value = environment.get(VARIABLE);
    return value == null || value.isBlank() ? Optional.empty() : Optional.of(new SonarToken(value.strip()));
  }

  @Override
  public String toString() {
    return "SonarToken[***]";
  }
}
