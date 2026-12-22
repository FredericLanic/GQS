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

import com.kycox.gqs.adapters.docker.DockerCli;
import com.kycox.gqs.adapters.trusted.SourceCopy;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.StepResult;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Le conteneur de confiance de Gitleaks. Il lit une copie neuve des sources d'origine, sans réseau, sans droit Linux,
 * sans système en écriture, et ne reçoit aucun jeton. Rien de ce que le dépôt contient ne règle l'outil : la
 * configuration, la liste d'oublis ({@code .gitleaksignore}) et les commentaires {@code gitleaks:allow} du dépôt sont
 * ignorés, sinon un dépôt pourrait cacher ses propres secrets.
 */
final class GitleaksContainer {

  private static final Duration SCAN_TIMEOUT = Duration.ofMinutes(20);
  private static final String USER = "1000:1000";
  /** Le code de sortie de Gitleaks quand il a trouvé un secret (il vaut 1 par défaut, comme une panne). */
  static final int LEAKS_FOUND = 2;
  /** Où Gitleaks voit les sources, dans le conteneur. */
  static final String SOURCES = SourceCopy.SOURCES;

  /**
   * Une ligne par secret : règle, fichier, ligne. Rien d'autre : ni le secret, ni la ligne qui le contient.
   */
  private static final String REPORT_TEMPLATE = "{{ range . }}{{ .RuleID }}|{{ .File }}|{{ .StartLine }}\\n{{ end }}";

  /**
   * Le script de préparation, lancé sans réseau. Il retire le {@code .git} et les réglages de Gitleaks que le dépôt
   * pourrait contenir à sa racine, écrit les nôtres, puis donne les fichiers à l'utilisateur du conteneur. Il écrit
   * enfin le nombre de fichiers copiés : une copie vide ne doit pas passer pour « aucun secret ».
   */
  private static final String PREPARATION = "rm -rf /scan/src/.git /scan/src/.gitleaks.toml /scan/src/.gitleaksignore"
      + " && printf '" + REPORT_TEMPLATE + "' > /scan/report.tmpl"
      + " && printf '[extend]\\nuseDefault = true\\n' > /scan/gqs.toml"
      + " && : > /scan/empty"
      + " && chown -R " + USER + " /scan"
      + " && find /scan/src -type f | wc -l";

  private final DockerCli docker;
  private final GitleaksSettings settings;
  private final ResourceLimits limits;
  private final SourceCopy copy;
  private volatile String active;

  GitleaksContainer(DockerCli docker, GitleaksSettings settings, ResourceLimits limits, Consumer<String> warnings) {
    this.docker = docker;
    this.settings = settings;
    this.limits = limits;
    this.copy = new SourceCopy(docker, limits, warnings, "Gitleaks", "gl");
  }

  /**
   * Lance Gitleaks et attend sa fin ; détruit ensuite tout ce qu'il a créé, même en cas d'échec.
   *
   * @throws AnalysisException Docker n'a pas pu préparer la copie des sources
   */
  Scan scan(Path sources) {
    String name = "gqs-" + UUID.randomUUID().toString().substring(0, 8);
    active = name;
    try {
      int filesCopied = copySources(name, sources, settings.image());
      return new Scan(docker.run(gitleaksArguments(name), SCAN_TIMEOUT), filesCopied);
    } finally {
      destroy(name);
      active = null;
    }
  }

  /** Détruit la recherche en cours, quand la commande est interrompue (Ctrl+C). Sans effet sinon. */
  void cancel() {
    String name = active;
    if (name != null) {
      destroy(name);
    }
  }

  /** @return le nombre de fichiers copiés */
  int copySources(String name, Path sources, String image) {
    return copy.copySources(name, sources, image, PREPARATION);
  }

  /** Ce que Gitleaks a rendu, et combien de fichiers on lui a donnés. */
  record Scan(StepResult result, int filesCopied) {
  }

  private List<String> gitleaksArguments(String name) {
    List<String> arguments = new ArrayList<>(List.of("run", "--rm", "--name", name + "-gitleaks", "--init",
        "--user", USER, "--cap-drop", "ALL", "--security-opt", "no-new-privileges",
        "--read-only", "--tmpfs", "/tmp:size=256m",
        "--memory", limits.memory(), "--memory-swap", limits.memory(),
        "--cpus", String.valueOf(limits.cpus()), "--pids-limit", String.valueOf(limits.processes()),
        "--network", "none", "--volume", copy.volume(name) + ":/scan:ro", settings.image()));
    arguments.addAll(List.of("dir", SOURCES, "--config", "/scan/gqs.toml", "--gitleaks-ignore-path", "/scan/empty",
        "--ignore-gitleaks-allow", "--redact", "--no-banner", "--log-level", "error",
        "--exit-code", String.valueOf(LEAKS_FOUND),
        "--report-format", "template", "--report-template", "/scan/report.tmpl", "--report-path", "-"));
    return arguments;
  }

  void destroy(String name) {
    copy.destroy(name, name + "-gitleaks");
  }
}
