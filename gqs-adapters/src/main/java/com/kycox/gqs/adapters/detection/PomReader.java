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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Cherche le Java que demande un projet Maven, dans son {@code pom.xml} et ceux de ses modules : le plus élevé
 * l'emporte. Rien n'est exécuté : un parent hors du dépôt ou un profil Maven ne sont pas lus.
 */
final class PomReader {

  /** Au-delà, le dépôt est refusé : il pourrait n'être fait que pour épuiser GQS. */
  private static final int MAXIMUM_POMS = 200;
  private static final int MAXIMUM_REFERENCES = 5;
  private static final List<String> LEVEL_PROPERTIES =
      List.of("maven.compiler.release", "maven.compiler.target", "maven.compiler.source", "java.version");
  private static final Pattern REFERENCE = Pattern.compile("\\$\\{([^}]+)}");

  /** @return le Java demandé, ou rien si aucun {@code pom.xml} ne l'indique */
  OptionalInt requiredJava(ProjectFiles files) {
    return scan(files).java();
  }

  /** Ce que les {@code pom.xml} disent : le Java demandé, et les dossiers des modules lus (vide : la racine). */
  record Scan(OptionalInt java, List<String> moduleDirectories) {
  }

  Scan scan(ProjectFiles files) {
    int highest = 0;
    List<String> directories = new ArrayList<>();
    Set<String> visited = new HashSet<>();
    Deque<Module> pending = new ArrayDeque<>();
    pending.add(new Module("", Map.of()));
    while (!pending.isEmpty()) {
      Module module = pending.remove();
      if (!visited.add(module.directory())) {
        continue;
      }
      if (visited.size() > MAXIMUM_POMS) {
        throw new InvalidProjectConfigurationException("pom.xml : plus de " + MAXIMUM_POMS + " modules.");
      }
      Optional<byte[]> content = files.read(module.pomPath());
      if (content.isEmpty()) {
        continue;
      }
      PomDocument pom = PomDocument.parse(content.get());
      directories.add(module.directory());
      Map<String, String> properties = new HashMap<>(module.inheritedProperties());
      properties.putAll(pom.properties());
      highest = Math.max(highest, highestLevel(pom, properties));
      for (String directory : pom.modules()) {
        pending.add(new Module(module.child(directory), properties));
      }
    }
    return new Scan(highest == 0 ? OptionalInt.empty() : OptionalInt.of(highest), List.copyOf(directories));
  }

  private static int highestLevel(PomDocument pom, Map<String, String> properties) {
    int highest = 0;
    for (String name : LEVEL_PROPERTIES) {
      highest = Math.max(highest, level(properties.get(name), properties));
    }
    for (String value : pom.compilerLevels()) {
      highest = Math.max(highest, level(value, properties));
    }
    return highest;
  }

  /** Une valeur écrite {@code ${java.version}} est cherchée dans les propriétés. */
  private static int level(String value, Map<String, String> properties) {
    String resolved = value;
    for (int i = 0; i < MAXIMUM_REFERENCES && resolved != null; i++) {
      Matcher reference = REFERENCE.matcher(resolved.strip());
      if (!reference.matches()) {
        break;
      }
      resolved = properties.get(reference.group(1));
    }
    return resolved == null ? 0 : JavaLevel.parse(resolved).orElse(0);
  }

  private record Module(String directory, Map<String, String> inheritedProperties) {

    String pomPath() {
      return directory.isEmpty() ? "pom.xml" : directory + "/pom.xml";
    }

    /**
     * Le chemin est ramené à sa forme simple : un module qui revient en arrière n'est ainsi lu qu'une fois.
     * Un chemin qui sort du dépôt garde ses {@code ..} : {@link ProjectFiles} le refusera.
     */
    String child(String name) {
      Deque<String> segments = new ArrayDeque<>();
      for (String segment : (directory + "/" + name).split("[/\\\\]")) {
        if (segment.equals("..") && !segments.isEmpty() && !segments.getLast().equals("..")) {
          segments.removeLast();
        } else if (!segment.isEmpty() && !segment.equals(".")) {
          segments.addLast(segment);
        }
      }
      return String.join("/", segments);
    }
  }
}
