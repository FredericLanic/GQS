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
import java.util.OptionalDouble;
import java.util.stream.Collectors;

/**
 * Le contrôle « code Java sans problème de sécurité » (D44, D45) : un problème de priorité haute refuse le verdict ;
 * des problèmes de priorité moyenne seuls sont des avertissements, listés pour être relus. Une recherche qui n'a lu
 * aucune classe, ou qui n'a pas pu se faire, n'est pas évaluée : elle ne prouve rien.
 */
public final class CodeSecurityCheck {

  /** Le scope du contrôle : le code Java. */
  public static final String SCOPE = "java";
  /** Le nom du contrôle dans le verdict. */
  public static final String NAME = "security";
  /** Combien d'exemples le détail en montre : tous ceux que la recherche garde (50 par priorité), pour les relire. */
  static final int SHOWN_EXAMPLES = 50;

  private CodeSecurityCheck() {
  }

  public static CheckResult evaluate(CodeFindings findings) {
    if (findings.high() > 0) {
      return result(CheckStatus.FAILED, failure(findings));
    }
    if (findings.medium() > 0) {
      return result(CheckStatus.WARNING, warning(findings));
    }
    // Aucune classe lue n'est pas « rien trouvé » : sans code compilé, l'outil n'a rien jugé.
    return findings.classesRead() == 0 ? notEvaluated("aucune classe lue pour la recherche")
        : result(CheckStatus.PASSED, findings.classesRead() == 1 ? "1 classe lue pour la recherche"
            : findings.classesRead() + " classes lues pour la recherche");
  }

  /** La recherche a échoué : le verdict ne peut pas affirmer que le code est sûr. */
  public static CheckResult notEvaluated(String reason) {
    return result(CheckStatus.NOT_EVALUATED, reason);
  }

  /** Les problèmes de priorité haute, puis le nombre de ceux de priorité moyenne qui restent à relire. */
  private static String failure(CodeFindings findings) {
    String detail = findings.high() == 1 ? "1 problème de sécurité de priorité haute" : findings.high()
        + " problèmes de sécurité de priorité haute";
    String shown = shown(findings.examples(), true, findings.high());
    return detail + (shown.isEmpty() ? "" : " : " + shown)
        + (findings.medium() > 0 ? " ; " + findings.medium() + " de priorité moyenne à relire" : "");
  }

  private static String warning(CodeFindings findings) {
    String detail = findings.medium() == 1 ? "1 problème de sécurité de priorité moyenne à relire"
        : findings.medium() + " problèmes de sécurité de priorité moyenne à relire";
    String shown = shown(findings.examples(), false, findings.medium());
    return detail + (shown.isEmpty() ? "" : " : " + shown);
  }

  /** Les premiers exemples de la priorité demandée, puis ce qui n'est pas montré (le total vient de l'outil). */
  private static String shown(List<CodeFinding> examples, boolean high, int total) {
    List<CodeFinding> ofPriority = examples.stream().filter(finding -> finding.high() == high).toList();
    if (ofPriority.isEmpty()) {
      return "";
    }
    String text = ofPriority.stream().limit(SHOWN_EXAMPLES).map(finding -> finding.type() + " " + finding.location())
        .collect(Collectors.joining(" ; "));
    int hidden = Math.max(0, total - Math.min(SHOWN_EXAMPLES, ofPriority.size()));
    return text + (hidden > 0 ? " ; et " + hidden + " de plus" : "");
  }

  private static CheckResult result(CheckStatus status, String detail) {
    return new CheckResult(SCOPE, NAME, status, OptionalDouble.empty(), OptionalDouble.empty(), detail);
  }
}
