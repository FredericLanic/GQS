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

/**
 * Ce que la recherche de secrets a conclu. Les exemples sont ceux que l'outil a pu rapporter : un secret trouvé dont
 * aucun exemple n'a pu être lu compte quand même ({@code found}).
 *
 * @param found au moins un secret a été trouvé
 * @param examples quelques secrets trouvés, vide si {@code found} est faux
 * @param filesCopied combien de fichiers ont été donnés à l'outil : zéro dit que la copie a échoué en silence, et qu'un
 *     « aucun secret » ne prouverait rien. Gitleaks en laisse certains de côté (voir D42) : c'est un nombre de fichiers
 *     copiés, pas de fichiers lus.
 */
public record SecretFindings(boolean found, List<SecretFinding> examples, int filesCopied) {

  public SecretFindings {
    examples = List.copyOf(examples);
    if (filesCopied < 0) {
      throw new IllegalArgumentException("Nombre de fichiers impossible : " + filesCopied);
    }
    if (!found && !examples.isEmpty()) {
      throw new IllegalArgumentException("Des exemples sans secret trouvé");
    }
  }

  /** Aucun secret. */
  public static SecretFindings none(int filesCopied) {
    return new SecretFindings(false, List.of(), filesCopied);
  }

  /** Au moins un secret trouvé ; les exemples peuvent être vides si l'outil n'en a pas rapporté de lisible. */
  public static SecretFindings found(List<SecretFinding> examples, int filesCopied) {
    return new SecretFindings(true, examples, filesCopied);
  }
}
