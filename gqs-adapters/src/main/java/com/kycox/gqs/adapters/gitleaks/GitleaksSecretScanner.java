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
package com.kycox.gqs.adapters.gitleaks;

import com.kycox.gqs.adapters.docker.ProcessDockerCli;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.SecretFindings;
import com.kycox.gqs.core.SecretScanner;
import com.kycox.gqs.core.StepResult;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/**
 * La recherche de secrets par Gitleaks, dans le conteneur de confiance. Le verdict vient du code de sortie, pas du
 * texte : 0 aucun secret, 2 au moins un secret, tout autre code est une panne.
 */
public final class GitleaksSecretScanner implements SecretScanner {

  private final GitleaksContainer container;

  /** La recherche avec le vrai Docker. */
  public static GitleaksSecretScanner create(GitleaksSettings settings, ResourceLimits limits,
      Consumer<String> warnings) {
    return new GitleaksSecretScanner(
        new GitleaksContainer(new ProcessDockerCli(List.of("docker")), settings, limits, warnings));
  }

  GitleaksSecretScanner(GitleaksContainer container) {
    this.container = container;
  }

  @Override
  public SecretFindings scan(Path sources) {
    GitleaksContainer.Scan scan = container.scan(sources);
    StepResult result = scan.result();
    if (result.timedOut()) {
      throw new AnalysisException("Gitleaks a dépassé sa durée maximale.");
    }
    return switch (result.exitCode()) {
      case 0 -> SecretFindings.none(scan.filesCopied());
      case GitleaksContainer.LEAKS_FOUND -> SecretFindings.found(GitleaksReport.read(result.output()), scan.filesCopied());
      // Le journal de l'outil peut citer des noms de fichiers choisis par le dépôt : il n'est pas repris.
      default -> throw new AnalysisException("Gitleaks a échoué (code " + result.exitCode() + ").");
    };
  }

  @Override
  public void cancel() {
    container.cancel();
  }
}
