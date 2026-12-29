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

import com.kycox.gqs.core.AnalysisStep;
import com.kycox.gqs.core.BuildOutputs;
import com.kycox.gqs.core.BuildStep;
import com.kycox.gqs.core.JavaRuntime;
import com.kycox.gqs.core.Sandbox;
import com.kycox.gqs.core.SandboxSession;
import com.kycox.gqs.core.StepResult;
import java.nio.file.Path;

/** Un bac à sable qui raconte chacune de ses étapes : sans cela, le build reste muet plusieurs minutes. */
final class ProgressSandbox implements Sandbox {

  private final Sandbox sandbox;
  private final Progress progress;

  ProgressSandbox(Sandbox sandbox, Progress progress) {
    this.sandbox = sandbox;
    this.progress = progress;
  }

  @Override
  public SandboxSession open(Path sources, JavaRuntime java) {
    SandboxSession session = sandbox.open(sources, java);
    return new SandboxSession() {
      private int steps;

      @Override
      public StepResult run(BuildStep step) {
        steps++;
        return progress.during(kind(step), "Étape " + steps + " du bac à sable : " + describe(step),
            () -> session.run(step));
      }

      @Override
      public BuildOutputs outputs() {
        return session.outputs();
      }

      @Override
      public void close() {
        session.close();
      }
    };
  }

  /** Le réseau les distingue : il n'est ouvert, et filtré, que pour les dépendances. */
  private static AnalysisStep kind(BuildStep step) {
    return switch (step.network()) {
      case DEPENDENCIES_ONLY -> AnalysisStep.DEPENDENCIES;
      case NONE -> AnalysisStep.BUILD;
    };
  }

  private static String describe(BuildStep step) {
    return switch (step.network()) {
      case DEPENDENCIES_ONLY -> "téléchargement des dépendances (seuls les dépôts de dépendances sont joignables)";
      case NONE -> "build et tests, sans réseau";
    };
  }
}
