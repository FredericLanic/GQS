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
 * Ce que la recherche de problèmes de sécurité dans le code Java a rendu.
 *
 * @param high nombre de problèmes de priorité haute
 * @param medium nombre de problèmes de priorité moyenne
 * @param examples quelques problèmes, pour les montrer ; peut être vide même s'il y en a (outil muet)
 * @param classesRead combien de classes l'outil a lues : zéro veut dire qu'il n'a rien jugé
 */
public record CodeFindings(int high, int medium, List<CodeFinding> examples, int classesRead) {

  public CodeFindings {
    examples = List.copyOf(examples);
    if (high < 0 || medium < 0) {
      throw new IllegalArgumentException("Nombre de problèmes impossible : " + high + ", " + medium);
    }
    if (high + medium == 0 && !examples.isEmpty()) {
      throw new IllegalArgumentException("Des exemples sans problème trouvé");
    }
    if (classesRead < 0) {
      throw new IllegalArgumentException("Nombre de classes impossible : " + classesRead);
    }
  }

  /** Aucun problème de priorité haute ou moyenne. */
  public static CodeFindings none(int classesRead) {
    return new CodeFindings(0, 0, List.of(), classesRead);
  }

  /** Au moins un problème ; les exemples peuvent être vides si l'outil n'en a pas rapporté de lisible. */
  public static CodeFindings found(int high, int medium, List<CodeFinding> examples, int classesRead) {
    return new CodeFindings(high, medium, examples, classesRead);
  }

  /** Au moins un problème, de n'importe quelle priorité. */
  public boolean hasProblems() {
    return high + medium > 0;
  }
}
