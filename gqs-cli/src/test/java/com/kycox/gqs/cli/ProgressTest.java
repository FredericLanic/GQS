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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.core.AnalysisRequest;
import com.kycox.gqs.core.BuildOutputs;
import com.kycox.gqs.core.BuildStep;
import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.NetworkAccess;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.Sandbox;
import com.kycox.gqs.core.SandboxSession;
import com.kycox.gqs.core.StepResult;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class ProgressTest {

  private final StringWriter written = new StringWriter();
  private final PrintWriter err = new PrintWriter(written, true);

  @Test
  void tellsTheWorkThenItsDuration() {
    Progress progress = new Progress(() -> err, Duration.ofMinutes(1));

    String result = progress.during("Clone", () -> "fait");

    assertThat(result).isEqualTo("fait");
    assertThat(written.toString()).contains("Clone ...").contains("terminé en 0 s").doesNotContain("toujours");
  }

  @Test
  void showsSignsOfLifeWhileTheWorkLasts() {
    Progress progress = new Progress(() -> err, Duration.ofMillis(20));

    progress.during("Long", () -> {
      sleep(300);
      return null;
    });

    assertThat(written.toString()).contains("toujours en cours");
  }

  @Test
  void writesNothingAfterTheEndOfTheWork() {
    Progress progress = new Progress(() -> err, Duration.ofMillis(20));

    progress.during("Court", () -> {
      sleep(100);
      return null;
    });
    int lines = written.toString().lines().toList().size();
    sleep(150);

    List<String> all = written.toString().lines().toList();
    assertThat(all).hasSize(lines);
    assertThat(all.getLast()).startsWith("  terminé en");
  }

  @Test
  void leavesNoDurationWhenTheWorkFailsAndStopsTheSignsOfLife() {
    Progress progress = new Progress(() -> err, Duration.ofMillis(20));

    assertThatThrownBy(() -> progress.during("Raté", () -> {
      throw new IllegalStateException("échec");
    })).isInstanceOf(IllegalStateException.class);
    int lines = written.toString().lines().toList().size();
    sleep(100);

    assertThat(written.toString()).doesNotContain("terminé");
    assertThat(written.toString().lines().toList()).hasSize(lines);
  }

  @Test
  void writesDurationsInSecondsThenInMinutes() {
    assertThat(Progress.format(Duration.ofSeconds(42))).isEqualTo("42 s");
    assertThat(Progress.format(Duration.ofSeconds(65))).isEqualTo("1 min 05 s");
  }

  @Test
  void numbersAndDescribesTheStepsOfTheSandbox() {
    Progress progress = new Progress(() -> err, Duration.ofMinutes(1));
    List<String> calls = new java.util.ArrayList<>();
    Sandbox sandbox = (sources, java) -> new SandboxSession() {
      @Override
      public StepResult run(BuildStep step) {
        calls.add("run");
        return new StepResult(0, false, "");
      }

      @Override
      public BuildOutputs outputs() {
        calls.add("outputs");
        return null;
      }

      @Override
      public void close() {
        calls.add("close");
      }
    };

    SandboxSession session = new ProgressSandbox(sandbox, progress).open(Path.of("."), null);
    session.run(new BuildStep(List.of("mvn"), NetworkAccess.DEPENDENCIES_ONLY, Duration.ofMinutes(1)));
    session.run(new BuildStep(List.of("mvn"), NetworkAccess.NONE, Duration.ofMinutes(1)));
    session.outputs();
    session.close();

    assertThat(calls).containsExactly("run", "run", "outputs", "close");
    assertThat(written.toString())
        .contains("Étape 1 du bac à sable : téléchargement des dépendances")
        .contains("Étape 2 du bac à sable : build et tests, sans réseau");
  }

  @Test
  void tellsTheAnalysisAndPassesEveryCallOn() {
    Progress progress = new Progress(() -> err, Duration.ofMinutes(1));
    List<String> calls = new java.util.ArrayList<>();
    ProgressAnalyser analyser = new ProgressAnalyser(new CodeAnalyser() {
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
    }, progress);

    analyser.checkReady();
    analyser.analyse(null);
    analyser.cancel();

    assertThat(calls).containsExactly("checkReady", "analyse", "cancel");
    assertThat(written.toString()).contains("serveur et jeton vérifiés").contains("Sonar : analyse");
  }

  private static void sleep(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
