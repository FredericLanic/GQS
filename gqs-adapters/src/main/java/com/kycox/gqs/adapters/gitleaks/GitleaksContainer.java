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
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.StepResult;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Le conteneur de confiance de Gitleaks. Il lit une copie neuve des sources d'origine, sans réseau, sans droit Linux,
 * sans système en écriture, et ne reçoit aucun jeton. Rien de ce que le dépôt contient ne règle l'outil : la
 * configuration, la liste d'oublis ({@code .gitleaksignore}) et les commentaires {@code gitleaks:allow} du dépôt sont
 * ignorés, sinon un dépôt pourrait cacher ses propres secrets.
 */
final class GitleaksContainer {

  private static final Duration SETUP_TIMEOUT = Duration.ofMinutes(10);
  private static final Duration SCAN_TIMEOUT = Duration.ofMinutes(20);
  private static final String USER = "1000:1000";
  /** Un nombre de fichiers : des chiffres seulement, pas de taille démesurée. */
  private static final Pattern FILE_COUNT = Pattern.compile("[0-9]{1,9}");
  /** Le code de sortie de Gitleaks quand il a trouvé un secret (il vaut 1 par défaut, comme une panne). */
  static final int LEAKS_FOUND = 2;
  /** Où Gitleaks voit les sources, dans le conteneur. */
  static final String SOURCES = "/scan/src";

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
  private final Consumer<String> warnings;
  private volatile String active;

  GitleaksContainer(DockerCli docker, GitleaksSettings settings, ResourceLimits limits, Consumer<String> warnings) {
    this.docker = docker;
    this.settings = settings;
    this.limits = limits;
    this.warnings = warnings;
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
    require("volume", "create", volume(name));
    // Root, mais sans réseau et avec seulement les droits qu'il faut pour retirer des fichiers et les donner.
    require("create", "--name", copy(name), "--network", "none", "--user", "0",
        "--cap-drop", "ALL", "--cap-add", "CHOWN", "--cap-add", "DAC_OVERRIDE", "--cap-add", "FOWNER",
        "--security-opt", "no-new-privileges",
        "--memory", limits.memory(), "--memory-swap", limits.memory(),
        "--pids-limit", String.valueOf(limits.processes()),
        "--volume", volume(name) + ":/scan", "--entrypoint", "sh", image, "-c", PREPARATION);
    require("cp", sources.toAbsolutePath() + "/.", copy(name) + ":" + SOURCES);
    int filesCopied = countFiles(require("start", "--attach", copy(name)));
    require("rm", "--volumes", copy(name));
    return filesCopied;
  }

  /** Le dernier mot de la préparation : un entier. Autre chose, c'est que la préparation n'a pas fait ce qu'on croit. */
  private static int countFiles(StepResult preparation) {
    String last = preparation.output().lines().map(String::strip).filter(line -> !line.isEmpty())
        .reduce((first, second) -> second).orElse("");
    if (!FILE_COUNT.matcher(last).matches()) {
      throw new AnalysisException("Gitleaks impossible à préparer : nombre de fichiers copiés illisible.");
    }
    return Integer.parseInt(last);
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
        "--network", "none", "--volume", volume(name) + ":/scan:ro", settings.image()));
    arguments.addAll(List.of("dir", SOURCES, "--config", "/scan/gqs.toml", "--gitleaks-ignore-path", "/scan/empty",
        "--ignore-gitleaks-allow", "--redact", "--no-banner", "--log-level", "error",
        "--exit-code", String.valueOf(LEAKS_FOUND),
        "--report-format", "template", "--report-template", "/scan/report.tmpl", "--report-path", "-"));
    return arguments;
  }

  private StepResult require(String... arguments) {
    StepResult result = docker.run(List.of(arguments), SETUP_TIMEOUT);
    if (!result.succeeded()) {
      // La sortie de Docker peut citer des noms de fichiers du dépôt : elle n'est pas reprise.
      throw new AnalysisException("Gitleaks impossible à préparer (docker " + arguments[0] + ", code "
          + result.exitCode() + ").");
    }
    return result;
  }

  void destroy(String name) {
    remove("rm", "--force", "--volumes", name + "-gitleaks");
    remove("rm", "--force", "--volumes", copy(name));
    remove("volume", "rm", "--force", volume(name));
  }

  /** Un reste sur le disque ne change pas le résultat : un avertissement suffit. */
  private void remove(String... arguments) {
    StepResult result = docker.run(List.of(arguments), SETUP_TIMEOUT);
    if (!result.succeeded()) {
      warnings.accept("Avertissement : docker " + String.join(" ", arguments) + " a échoué : "
          + result.output().strip());
    }
  }

  private static String volume(String name) {
    return name + "-gl";
  }

  private static String copy(String name) {
    return name + "-glcopy";
  }
}
