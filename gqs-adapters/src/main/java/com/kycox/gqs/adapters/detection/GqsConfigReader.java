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

import com.kycox.gqs.core.InvalidProjectConfigurationException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.snakeyaml.engine.v2.api.Load;
import org.snakeyaml.engine.v2.api.LoadSettings;
import org.snakeyaml.engine.v2.exceptions.YamlEngineException;

/**
 * Lit le fichier facultatif {@code gqs.yml}. Toute clé inconnue est refusée : une faute de frappe ne doit pas
 * passer pour une demande suivie. Aucun objet n'est créé à partir du fichier, et les messages ne le recopient pas.
 */
final class GqsConfigReader {

  static final String FILE = "gqs.yml";

  GqsConfig read(ProjectFiles files) {
    Optional<byte[]> content = files.read(FILE);
    if (content.isEmpty()) {
      return GqsConfig.EMPTY;
    }
    Object document = load(content.get());
    if (document == null) {
      return GqsConfig.EMPTY;
    }
    Map<String, Object> root = section(document, "le fichier", List.of("java", "maven"));
    OptionalInt java = root.containsKey("java") ? java(root.get("java")) : OptionalInt.empty();
    List<String> profiles = List.of();
    if (root.containsKey("maven")) {
      Map<String, Object> maven = section(root.get("maven"), "maven", List.of("profiles"));
      profiles = maven.containsKey("profiles") ? profiles(maven.get("profiles")) : List.of();
    }
    return new GqsConfig(java, profiles);
  }

  private static Object load(byte[] content) {
    try {
      String text = StandardCharsets.UTF_8.newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(content)).toString();
      // Les alias (&a, *a) servent à gonfler un fichier : ils sont refusés.
      LoadSettings settings = LoadSettings.builder()
          .setAllowDuplicateKeys(false)
          .setMaxAliasesForCollections(0)
          .build();
      return new Load(settings).loadFromString(text);
    } catch (CharacterCodingException | YamlEngineException e) {
      throw invalid("le fichier n'est pas un YAML acceptable");
    }
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> section(Object value, String name, List<String> allowedKeys) {
    if (!(value instanceof Map<?, ?> map)) {
      throw invalid(name + " doit être une section");
    }
    for (Object key : map.keySet()) {
      if (!allowedKeys.contains(key)) {
        throw invalid("clé inconnue dans " + name + " (clés admises : " + String.join(", ", allowedKeys) + ")");
      }
    }
    return (Map<String, Object>) map;
  }

  private static OptionalInt java(Object value) {
    if (value instanceof Integer || value instanceof Double || value instanceof String) {
      OptionalInt level = JavaLevel.parse(String.valueOf(value));
      if (level.isPresent()) {
        return level;
      }
    }
    throw invalid("java doit être un numéro de version, par exemple 21");
  }

  private static List<String> profiles(Object value) {
    if (!(value instanceof List<?> list)) {
      throw invalid("maven.profiles doit être une liste");
    }
    List<String> profiles = new ArrayList<>();
    for (Object profile : list) {
      if (!(profile instanceof String text)) {
        throw invalid("maven.profiles ne doit contenir que des noms");
      }
      profiles.add(text);
    }
    return profiles;
  }

  private static InvalidProjectConfigurationException invalid(String reason) {
    return new InvalidProjectConfigurationException(FILE + " : " + reason + ".");
  }
}
