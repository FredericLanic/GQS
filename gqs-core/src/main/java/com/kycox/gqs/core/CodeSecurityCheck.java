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

import java.util.OptionalDouble;
import java.util.stream.Collectors;

/**
 * Le contrôle « code Java sans problème de sécurité » (D44) : un problème de priorité haute ou moyenne refuse le
 * verdict. Une recherche qui n'a lu aucune classe, ou qui n'a pas pu se faire, n'est pas évaluée : elle ne prouve rien.
 */
public final class CodeSecurityCheck {

  /** Le scope du contrôle : le code Java. */
  public static final String SCOPE = "java";
  /** Le nom du contrôle dans le verdict. */
  public static final String NAME = "security";
  /** Combien d'exemples le détail en montre. */
  static final int SHOWN_EXAMPLES = 5;

  private CodeSecurityCheck() {
  }

  public static CheckResult evaluate(CodeFindings findings) {
    if (!findings.found()) {
      // Aucune classe lue n'est pas « rien trouvé » : sans code compilé, l'outil n'a rien jugé.
      return findings.classesRead() == 0 ? notEvaluated("aucune classe lue pour la recherche")
          : result(CheckStatus.PASSED, findings.classesRead() == 1 ? "1 classe lue pour la recherche"
              : findings.classesRead() + " classes lues pour la recherche");
    }
    return result(CheckStatus.FAILED, detail(findings));
  }

  /** La recherche a échoué : le verdict ne peut pas affirmer que le code est sûr. */
  public static CheckResult notEvaluated(String reason) {
    return result(CheckStatus.NOT_EVALUATED, reason);
  }

  private static String detail(CodeFindings findings) {
    if (findings.examples().isEmpty()) {
      return "au moins un problème de sécurité trouvé";
    }
    String shown = findings.examples().stream().limit(SHOWN_EXAMPLES)
        .map(finding -> finding.type() + " " + finding.location() + (finding.high() ? " (haute)" : " (moyenne)"))
        .collect(Collectors.joining(" ; "));
    int hidden = findings.examples().size() - SHOWN_EXAMPLES;
    return "problèmes de sécurité : " + shown + (hidden > 0 ? " ; et au moins " + hidden + " de plus" : "");
  }

  private static CheckResult result(CheckStatus status, String detail) {
    return new CheckResult(SCOPE, NAME, status, OptionalDouble.empty(), OptionalDouble.empty(), detail);
  }
}
