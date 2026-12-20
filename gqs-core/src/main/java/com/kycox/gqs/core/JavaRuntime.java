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
 * Les versions de Java dans lesquelles GQS sait construire un projet : les versions à support long.
 * Un projet qui en demande une autre est construit avec la première qui suffit.
 */
public enum JavaRuntime {
  JAVA_17(17),
  JAVA_21(21),
  JAVA_25(25);

  /** Le choix quand le projet n'indique rien. */
  public static final JavaRuntime DEFAULT = JAVA_21;

  private final int version;

  JavaRuntime(int version) {
    this.version = version;
  }

  public int version() {
    return version;
  }

  /**
   * @param required version de Java que demande le projet ; 8 pour {@code 1.8}
   * @throws UnsupportedProjectException la version est plus récente que la plus récente prise en charge
   */
  public static JavaRuntime forRequired(int required) {
    for (JavaRuntime runtime : values()) {
      if (required <= runtime.version) {
        return runtime;
      }
    }
    throw new UnsupportedProjectException("Java " + required + " demandé : GQS construit jusqu'à Java "
        + values()[values().length - 1].version + ".");
  }
}
