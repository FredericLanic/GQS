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
package com.kycox.gqs.adapters.gitleaks;

import com.kycox.gqs.core.SecretFinding;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lit ce que Gitleaks écrit : une ligne « règle|fichier|ligne » par secret. Le fichier est un nom choisi par le dépôt
 * analysé : seules les lignes sobres sont gardées (ni retour à la ligne, ni caractère de commande qui brouillerait le
 * terminal). Une ligne refusée n'enlève rien au fait qu'un secret a été trouvé : c'est le code de sortie qui le dit.
 */
final class GitleaksReport {

  /** Combien d'exemples sont gardés : le verdict n'en montre que quelques-uns. */
  static final int MAXIMUM_EXAMPLES = 50;
  private static final Pattern LINE = Pattern.compile(
      "([a-z0-9][a-z0-9._-]{0,63})\\|" + Pattern.quote(GitleaksContainer.SOURCES) + "/"
          + "([\\p{L}\\p{N} ._/@+~=,#()\\[\\]-]{1,300})\\|([0-9]{1,9})");

  private GitleaksReport() {
  }

  static List<SecretFinding> read(String output) {
    List<SecretFinding> findings = new ArrayList<>();
    for (String line : output.lines().toList()) {
      Matcher matcher = LINE.matcher(line.strip());
      if (matcher.matches() && !matcher.group(2).contains("..") && Integer.parseInt(matcher.group(3)) >= 1) {
        findings.add(new SecretFinding(matcher.group(1), matcher.group(2), Integer.parseInt(matcher.group(3))));
        if (findings.size() == MAXIMUM_EXAMPLES) {
          break;
        }
      }
    }
    return findings;
  }
}
