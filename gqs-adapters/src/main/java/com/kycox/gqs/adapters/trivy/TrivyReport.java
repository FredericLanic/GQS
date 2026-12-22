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
package com.kycox.gqs.adapters.trivy;

import com.kycox.gqs.core.LibraryFinding;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lit ce que Trivy écrit : une ligne « faille|bibliothèque|gravité » par vulnérabilité. Le nom de la bibliothèque vient
 * d'un fichier du dépôt analysé : seules les lignes sobres sont gardées (ni retour à la ligne, ni caractère de commande
 * qui brouillerait le terminal). Une ligne refusée n'enlève rien au fait qu'une faille a été trouvée : c'est le code
 * de sortie qui le dit.
 */
final class TrivyReport {

  /** Combien d'exemples sont gardés : le verdict n'en montre que quelques-uns. */
  static final int MAXIMUM_EXAMPLES = 50;
  private static final Pattern LINE = Pattern.compile(
      "([A-Za-z0-9][A-Za-z0-9-]{2,39})\\|([A-Za-z0-9@][A-Za-z0-9._:@/+~-]{0,199})\\|(HIGH|CRITICAL)");

  private TrivyReport() {
  }

  static List<LibraryFinding> read(String output) {
    List<LibraryFinding> findings = new ArrayList<>();
    // La même faille dans un pom.xml et dans un fichier de verrouillage ne compte qu'une fois dans les exemples.
    for (String line : output.lines().distinct().toList()) {
      Matcher matcher = LINE.matcher(line.strip());
      if (matcher.matches()) {
        findings.add(new LibraryFinding(matcher.group(1), matcher.group(2), "CRITICAL".equals(matcher.group(3))));
        if (findings.size() == MAXIMUM_EXAMPLES) {
          break;
        }
      }
    }
    return findings;
  }
}
