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
 * Ce que la recherche de bibliothèques vulnérables a conclu. Les exemples sont ceux que l'outil a pu rapporter : une
 * faille trouvée dont aucun exemple n'a pu être lu compte quand même ({@code found}).
 *
 * @param found au moins une vulnérabilité haute ou critique a été trouvée
 * @param examples quelques vulnérabilités trouvées, vide si {@code found} est faux
 * @param filesCopied combien de fichiers ont été donnés à l'outil : zéro dit que la copie a échoué en silence, et
 *     qu'un « aucune faille » ne prouverait rien
 */
public record LibraryFindings(boolean found, List<LibraryFinding> examples, int filesCopied) {

  public LibraryFindings {
    examples = List.copyOf(examples);
    if (!found && !examples.isEmpty()) {
      throw new IllegalArgumentException("Des exemples sans faille trouvée");
    }
    if (filesCopied < 0) {
      throw new IllegalArgumentException("Nombre de fichiers impossible : " + filesCopied);
    }
  }

  /** Aucune faille haute ou critique. */
  public static LibraryFindings none(int filesCopied) {
    return new LibraryFindings(false, List.of(), filesCopied);
  }

  /** Au moins une faille ; les exemples peuvent être vides si l'outil n'en a pas rapporté de lisible. */
  public static LibraryFindings found(List<LibraryFinding> examples, int filesCopied) {
    return new LibraryFindings(true, examples, filesCopied);
  }
}
