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

/** Un bac à sable ouvert : les fichiers produits par une étape restent visibles des suivantes. */
public interface SandboxSession extends AutoCloseable {

  /**
   * @throws SandboxException le bac à sable n'a pas pu être préparé, ou la commande n'a pas pu être lancée
   */
  StepResult run(BuildStep step);

  /** Ce que les étapes ont produit ; valable tant que le bac à sable n'est pas détruit. */
  BuildOutputs outputs();

  /** Détruit le bac à sable et tout ce qu'il contient. */
  @Override
  void close();
}
