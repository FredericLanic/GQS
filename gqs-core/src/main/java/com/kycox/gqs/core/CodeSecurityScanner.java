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

/**
 * La recherche de problèmes de sécurité dans le code Java compilé (SpotBugs avec Find Security Bugs), par un outil de
 * confiance : il lit en lecture seule ce que le build a produit, sans réseau. Mis en œuvre par un adaptateur.
 */
public interface CodeSecurityScanner {

  /**
   * @param outputs ce que le build a produit (classes et bibliothèques), encore ouvert
   * @throws AnalysisException la recherche n'a pas pu se faire (build d'un autre genre, outil en panne, durée dépassée)
   */
  CodeFindings scan(BuildOutputs outputs);

  /** Arrête la recherche en cours et détruit ce qu'elle a créé, quand la commande est interrompue. Sans effet sinon. */
  void cancel();
}
