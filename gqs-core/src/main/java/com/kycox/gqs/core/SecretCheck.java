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
 * Le contrôle des secrets du dépôt entier : un seul secret trouvé le refuse (D42). Une recherche qui n'a pas pu se faire
 * n'est pas « aucun secret » : elle n'est pas évaluée.
 */
public final class SecretCheck {

  /** Le nom du contrôle dans le verdict. */
  public static final String NAME = "secrets";
  /** Combien d'exemples le détail en montre. */
  static final int SHOWN_EXAMPLES = 5;

  private SecretCheck() {
  }

  public static CheckResult evaluate(SecretFindings findings) {
    if (!findings.found()) {
      // Rien à chercher n'est pas « rien trouvé » : une copie vide ne prouve pas que le dépôt est sans secret.
      return findings.filesCopied() == 0 ? notEvaluated("aucun fichier copié pour la recherche")
          : result(CheckStatus.PASSED, findings.filesCopied() == 1 ? "1 fichier copié pour la recherche"
              : findings.filesCopied() + " fichiers copiés pour la recherche");
    }
    return result(CheckStatus.FAILED, detail(findings));
  }

  /** La recherche a échoué : le verdict ne peut pas affirmer que le dépôt est sans secret. */
  public static CheckResult notEvaluated(String reason) {
    return result(CheckStatus.NOT_EVALUATED, reason);
  }

  private static String detail(SecretFindings findings) {
    if (findings.examples().isEmpty()) {
      return "au moins un secret trouvé";
    }
    String shown = findings.examples().stream().limit(SHOWN_EXAMPLES)
        .map(finding -> finding.rule() + " " + finding.file() + ":" + finding.line())
        .collect(Collectors.joining(" ; "));
    int hidden = findings.examples().size() - SHOWN_EXAMPLES;
    return "secrets trouvés : " + shown + (hidden > 0 ? " ; et au moins " + hidden + " de plus" : "");
  }

  private static CheckResult result(CheckStatus status, String detail) {
    return new CheckResult(CheckResult.GLOBAL, NAME, status, OptionalDouble.empty(), OptionalDouble.empty(), detail);
  }
}
