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

import com.kycox.gqs.core.BuildOutputs;
import com.kycox.gqs.core.BuildStep;
import com.kycox.gqs.core.JavaRuntime;
import com.kycox.gqs.core.Sandbox;
import com.kycox.gqs.core.SandboxSession;
import com.kycox.gqs.core.StepResult;
import java.nio.file.Path;

/** Un bac à sable qui est aussi détruit quand la commande est interrompue. */
final class InterruptibleSandbox implements Sandbox {

  private final Sandbox sandbox;

  InterruptibleSandbox(Sandbox sandbox) {
    this.sandbox = sandbox;
  }

  @Override
  public SandboxSession open(Path sources, JavaRuntime java) {
    SandboxSession session = sandbox.open(sources, java);
    Cleanup cleanup = Cleanup.onExit(session::close);
    return new SandboxSession() {
      @Override
      public StepResult run(BuildStep step) {
        return session.run(step);
      }

      @Override
      public BuildOutputs outputs() {
        return session.outputs();
      }

      @Override
      public void close() {
        cleanup.close();
      }
    };
  }
}
