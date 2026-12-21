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
 * L'analyse du code par un outil de confiance (Sonar). Seul cet outil détient le jeton : le code jugé et son bac à
 * sable ne le voient jamais. Mis en œuvre par un adaptateur.
 */
public interface CodeAnalyser {

  /**
   * Vérifie, avant tout travail long, que l'analyse sera possible.
   *
   * @throws AnalysisException serveur injoignable ou jeton absent ou refusé
   */
  void checkReady();

  /** @throws AnalysisException l'analyse a échoué */
  QualityReport analyse(AnalysisRequest request);

  /** Arrête l'analyse en cours et détruit ce qu'elle a créé, quand la commande est interrompue. Sans effet sinon. */
  void cancel();
}
