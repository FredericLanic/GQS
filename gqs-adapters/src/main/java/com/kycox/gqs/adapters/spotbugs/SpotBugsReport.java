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
package com.kycox.gqs.adapters.spotbugs;

import com.kycox.gqs.core.CodeFinding;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lit ce que le conteneur de SpotBugs écrit : les lignes utiles de son rapport XML (un problème, sa ligne principale,
 * le résumé). La lecture se fait ligne à ligne, sans lecteur XML : le rapport décrit le code d'un inconnu et peut être
 * coupé au début si le conteneur en écrit beaucoup. Le résumé dit combien de problèmes il y a, même si certains
 * exemples ne sont pas lisibles. Les problèmes sont comptés par priorité sur toutes les lignes lues, même au-delà des
 * exemples gardés : une alerte haute ne se perd pas parmi des moyennes. Les noms de classes viennent du dépôt : seuls les noms sobres sont gardés.
 */
final class SpotBugsReport {

  /** Combien d'exemples sont gardés, pour chaque priorité : le verdict n'en montre que quelques-uns. */
  static final int MAXIMUM_EXAMPLES = 50;
  /** Quand la ligne d'un problème n'est pas lisible. */
  static final String UNKNOWN_LOCATION = "?";
  private static final Pattern BUG = Pattern.compile("<BugInstance type=\"([A-Z][A-Z0-9_]{0,79})\" priority=\"([12])\".*");
  private static final Pattern LOCATION = Pattern.compile(
      "<SourceLine classname=\"([\\p{L}\\p{N}_$.]{1,200})\" primary=\"true\" start=\"([0-9]{1,9})\".*");
  private static final Pattern SUMMARY_CLASSES = Pattern.compile("<FindBugsSummary .*total_classes=\"([0-9]{1,9})\".*");
  private static final Pattern SUMMARY_BUGS = Pattern.compile("<FindBugsSummary .*total_bugs=\"([0-9]{1,9})\".*");

  /**
   * Ce que le rapport dit : combien de classes lues, combien de problèmes (selon le résumé), combien de lignes de
   * problème de chaque priorité ont été lues, quelques exemples.
   */
  record Summary(int classesRead, int bugs, int high, int medium, List<CodeFinding> examples) {
  }

  private SpotBugsReport() {
  }

  static Summary read(String output) {
    List<CodeFinding> examples = new ArrayList<>();
    int classes = 0;
    int bugs = 0;
    int highCount = 0;
    int mediumCount = 0;
    String type = null;
    boolean high = false;
    for (String raw : output.lines().toList()) {
      String line = raw.strip();
      Matcher bug = BUG.matcher(line);
      Matcher location = LOCATION.matcher(line);
      Matcher summaryClasses = SUMMARY_CLASSES.matcher(line);
      Matcher summaryBugs = SUMMARY_BUGS.matcher(line);
      if (bug.matches()) {
        add(examples, type, UNKNOWN_LOCATION, high);
        type = bug.group(1);
        high = "1".equals(bug.group(2));
        if (high) {
          highCount++;
        } else {
          mediumCount++;
        }
      } else if (location.matches() && type != null) {
        add(examples, type, location.group(1) + ":" + location.group(2), high);
        type = null;
      } else if (summaryClasses.matches()) {
        classes = Integer.parseInt(summaryClasses.group(1));
        if (summaryBugs.matches()) {
          bugs = Integer.parseInt(summaryBugs.group(1));
        }
      }
    }
    add(examples, type, UNKNOWN_LOCATION, high);
    return new Summary(classes, bugs, highCount, mediumCount, examples);
  }

  private static void add(List<CodeFinding> examples, String type, String location, boolean high) {
    if (type != null && examples.stream().filter(example -> example.high() == high).count() < MAXIMUM_EXAMPLES) {
      examples.add(new CodeFinding(type, location, high));
    }
  }
}
