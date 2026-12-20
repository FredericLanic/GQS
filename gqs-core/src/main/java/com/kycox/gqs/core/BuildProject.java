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

/** Cas d'usage : construire et tester un projet cloné, dans un bac à sable détruit à la fin. */
public final class BuildProject {

  private final Sandbox sandbox;
  private final BuildRecipe recipe;

  public BuildProject(Sandbox sandbox, BuildRecipe recipe) {
    this.sandbox = sandbox;
    this.recipe = recipe;
  }

  public BuildResult build(Path sources, ProjectDescription project) {
    try (SandboxSession session = sandbox.open(sources, project.java())) {
      return recipe.build(session, project);
    }
  }
}
