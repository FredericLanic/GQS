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

import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.RepositoryUrl;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

/** Le dépôt désigné sur la ligne de commande, commun à {@code gqs analyse} et {@code gqs ajoute}. */
final class RepositoryArguments {

  @Parameters(paramLabel = "<url>", description = "Adresse du dépôt : https://github.com/auteur/depot")
  RepositoryUrl url;

  @Option(names = "--ref", paramLabel = "<ref>",
      description = "Branche, étiquette ou commit complet ; la branche par défaut sinon.")
  GitRef ref = GitRef.DEFAULT_BRANCH;

  /** Une référence telle qu'on la montre à l'utilisateur. */
  static String label(GitRef ref) {
    return GitRef.DEFAULT_BRANCH.equals(ref) ? "branche par défaut" : ref.name();
  }
}
