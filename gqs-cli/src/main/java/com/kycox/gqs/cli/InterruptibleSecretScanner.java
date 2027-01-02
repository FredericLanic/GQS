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

import com.kycox.gqs.core.SecretFindings;
import com.kycox.gqs.core.SecretScanner;
import java.nio.file.Path;

/** Une recherche de secrets qui est aussi arrêtée quand la commande est interrompue (Ctrl+C). */
final class InterruptibleSecretScanner implements SecretScanner {

  private final SecretScanner scanner;

  InterruptibleSecretScanner(SecretScanner scanner) {
    this.scanner = scanner;
  }

  @Override
  public SecretFindings scan(Path sources) {
    try (var _ = Cleanup.onExit(scanner::cancel)) {
      return scanner.scan(sources);
    }
  }

  @Override
  public void cancel() {
    scanner.cancel();
  }
}
