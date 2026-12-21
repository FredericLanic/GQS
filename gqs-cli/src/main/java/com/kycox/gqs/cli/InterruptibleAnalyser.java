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

import com.kycox.gqs.core.AnalysisRequest;
import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.QualityReport;

/** Une analyse qui est aussi arrêtée, et nettoyée, quand la commande est interrompue (Ctrl+C). */
final class InterruptibleAnalyser implements CodeAnalyser {

  private final CodeAnalyser analyser;

  InterruptibleAnalyser(CodeAnalyser analyser) {
    this.analyser = analyser;
  }

  @Override
  public void checkReady() {
    analyser.checkReady();
  }

  @Override
  public QualityReport analyse(AnalysisRequest request) {
    try (var _ = Cleanup.onExit(analyser::cancel)) {
      return analyser.analyse(request);
    }
  }

  @Override
  public void cancel() {
    analyser.cancel();
  }
}
