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
package com.kycox.gqs.core.analysis;

import com.kycox.gqs.core.CheckResult;
import com.kycox.gqs.core.ClonedRepository;
import com.kycox.gqs.core.Judgement;
import com.kycox.gqs.core.ProjectDescription;
import com.kycox.gqs.core.QualityReport;

/** Ce qu'une analyse annonce, au fur et à mesure : chaque fait est dit dès qu'il est connu. */
public interface AnalysisListener {

  void projectFetched(ClonedRepository repository, ProjectDescription project);

  void buildSucceeded();

  /**
   * @param output la sortie du build
   * @param reason la cause de l'échec, en une ligne
   */
  void buildFailed(String output, String reason);

  void sonarReported(QualityReport report);

  void secretsChecked(CheckResult check);

  void librariesChecked(CheckResult check);

  void codeSecurityChecked(CheckResult check);

  void judged(Judgement judgement);

  /** Appelé depuis le fil d'arrêt du programme. */
  void interrupting();
}
