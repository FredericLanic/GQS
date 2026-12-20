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

/** Un lieu isolé où exécuter du code inconnu ; mis en œuvre par un adaptateur. */
@FunctionalInterface
public interface Sandbox {

  /**
   * Ouvre un bac à sable neuf pour une copie des sources. Le dossier d'origine n'est jamais modifié.
   * L'ouverture ne crée rien : l'appelant a la session, et peut la détruire, avant que la préparation commence
   * avec la première étape.
   *
   * @param java le Java des étapes
   */
  SandboxSession open(Path sources, JavaRuntime java);
}
