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

import java.nio.file.Path;

/**
 * La recherche de bibliothèques vulnérables par un outil de confiance. Elle lit les fichiers de dépendances des sources
 * d'origine du clone figé (par exemple {@code pom.xml}, {@code package-lock.json}), jamais ce que le build a produit.
 * Mise en œuvre par un adaptateur.
 */
public interface LibraryScanner {

  /**
   * @param sources le clone figé
   * @throws AnalysisException la recherche n'a pas pu se faire (base de vulnérabilités introuvable, outil en panne,
   *     durée dépassée)
   */
  LibraryFindings scan(Path sources);

  /** Arrête la recherche en cours et détruit ce qu'elle a créé, quand la commande est interrompue. Sans effet sinon. */
  void cancel();
}
