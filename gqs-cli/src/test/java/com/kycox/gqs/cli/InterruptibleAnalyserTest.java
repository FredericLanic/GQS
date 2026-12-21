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

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.core.AnalysisRequest;
import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.QualityReport;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class InterruptibleAnalyserTest {

  private final List<String> calls = new ArrayList<>();

  private final CodeAnalyser analyser = new CodeAnalyser() {
    @Override
    public void checkReady() {
      calls.add("checkReady");
    }

    @Override
    public QualityReport analyse(AnalysisRequest request) {
      calls.add("analyse");
      return null;
    }

    @Override
    public void cancel() {
      calls.add("cancel");
    }
  };

  @Test
  void passesEveryCallToTheAnalyser() {
    InterruptibleAnalyser interruptible = new InterruptibleAnalyser(analyser);

    interruptible.checkReady();
    interruptible.cancel();

    assertThat(calls).containsExactly("checkReady", "cancel");
  }

  @Test
  void cancelsAnAnalysisThatIsStillRunningWhenTheProgramStops() {
    InterruptibleAnalyser interruptible = new InterruptibleAnalyser(new CodeAnalyser() {
      @Override
      public void checkReady() {
        // Sans objet ici.
      }

      @Override
      public QualityReport analyse(AnalysisRequest request) {
        Cleanup.runPending();
        return null;
      }

      @Override
      public void cancel() {
        calls.add("cancel");
      }
    });

    interruptible.analyse(null);

    assertThat(calls).containsExactly("cancel");
  }
}
