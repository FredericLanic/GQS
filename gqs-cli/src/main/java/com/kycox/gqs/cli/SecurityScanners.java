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

import com.kycox.gqs.core.CodeSecurityScanner;
import com.kycox.gqs.core.LibraryScanner;
import com.kycox.gqs.core.SecretScanner;

/**
 * Les contrôles de sécurité qui s'ajoutent à Sonar (G7b), chacun fait par son outil de confiance. Un contrôle de plus,
 * c'est un champ de plus ici, pas un argument de plus dans toute la chaîne.
 *
 * @param secrets la recherche de secrets (Gitleaks)
 * @param libraries la recherche de bibliothèques vulnérables (Trivy)
 * @param code la recherche de problèmes de sécurité dans le code Java compilé (SpotBugs)
 */
record SecurityScanners(SecretScanner secrets, LibraryScanner libraries, CodeSecurityScanner code) {

  /** Les mêmes recherches, arrêtées et nettoyées aussi quand la commande est interrompue (Ctrl+C). */
  SecurityScanners interruptible() {
    return new SecurityScanners(new InterruptibleSecretScanner(secrets), new InterruptibleLibraryScanner(libraries),
        new InterruptibleCodeScanner(code));
  }
}
