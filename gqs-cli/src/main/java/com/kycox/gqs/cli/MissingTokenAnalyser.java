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
package com.kycox.gqs.cli;

import com.kycox.gqs.adapters.sonar.SonarToken;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.AnalysisRequest;
import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.QualityReport;

/**
 * Prend la place de l'analyse quand le jeton Sonar manque : la commande le dit tout de suite, avant de cloner
 * et de construire, au lieu d'échouer après plusieurs minutes. {@code --help} marche sans jeton.
 */
final class MissingTokenAnalyser implements CodeAnalyser {

  static final String MESSAGE = "Jeton Sonar absent : définissez la variable " + SonarToken.VARIABLE
      + " (voir « Analyse Sonar » dans le README).";

  @Override
  public void checkReady() {
    throw new AnalysisException(MESSAGE);
  }

  @Override
  public QualityReport analyse(AnalysisRequest request) {
    throw new AnalysisException(MESSAGE);
  }

  @Override
  public void cancel() {
    // Rien n'a été lancé.
  }
}
