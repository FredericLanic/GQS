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
package com.kycox.gqs.adapters.trivy;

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
 * Le conteneur de confiance de Trivy. Deux temps, jamais mêlés. D'abord la base de vulnérabilités : un conteneur qui ne
 * voit aucune donnée du dépôt la télécharge dans un volume de GQS. Ensuite la recherche : un conteneur sans réseau lit
 * une copie neuve des sources d'origine, avec la base en lecture seule. Rien de ce que le dépôt contient ne règle
 * l'outil : sa configuration et sa liste d'oublis ({@code .trivyignore}) sont ignorées, sinon un dépôt pourrait cacher
 * ses propres failles.
 */
final class TrivyContainer {

  private static final Duration DATABASE_TIMEOUT = Duration.ofMinutes(15);
  private static final Duration SCAN_TIMEOUT = Duration.ofMinutes(20);
  private static final String USER = "1000:1000";
  /** Où Trivy voit sa base, dans les conteneurs. */
  private static final String CACHE = "/cache";
  /** Le code de sortie de Trivy quand il a trouvé une faille (il vaut 1 en cas de panne). */
  static final int VULNERABILITIES_FOUND = 7;

  /** Une ligne par faille : identifiant, bibliothèque, gravité. Rien d'autre. */
  private static final String REPORT_TEMPLATE =
      "{{ range . }}{{ range .Vulnerabilities }}{{ .VulnerabilityID }}|{{ .PkgName }}|{{ .Severity }}\\n{{ end }}{{ end }}";

  /**
   * Le script de préparation, lancé sans réseau. Il retire le {@code .git} et les réglages de Trivy que le dépôt pourrait
   * contenir à sa racine, écrit les nôtres, puis donne les fichiers à l'utilisateur du conteneur. Il écrit enfin le
   * nombre de fichiers copiés : une copie vide ne doit pas passer pour « aucune faille ».
   */
  private static final String PREPARATION =
      "rm -rf /scan/src/.git /scan/src/.trivyignore /scan/src/.trivyignore.yaml /scan/src/trivy.yaml"
          + " /scan/src/trivy.yml"
          + " && printf '" + REPORT_TEMPLATE + "' > /scan/report.tpl"
          + " && : > /scan/trivy.yaml"
          + " && : > /scan/empty"
          + " && chown -R " + USER + " /scan"
          + " && find /scan/src -type f | wc -l";

  private final DockerCli docker;
  private final TrivySettings settings;
  private final ResourceLimits limits;
  private final SourceCopy copy;
  private volatile String active;

  TrivyContainer(DockerCli docker, TrivySettings settings, ResourceLimits limits, Consumer<String> warnings) {
    this.docker = docker;
    this.settings = settings;
    this.limits = limits;
    this.copy = new SourceCopy(docker, limits, warnings, "Trivy", "tv");
  }

  /**
   * Met la base à jour, lance Trivy et attend sa fin ; détruit ensuite tout ce qu'il a créé, même en cas d'échec. La
   * base, elle, reste dans son volume pour l'analyse suivante.
   *
   * @throws AnalysisException la base n'a pas pu être mise à jour, ou Docker n'a pas pu préparer la
   *     copie des sources
   */
  Scan scan(Path sources) {
    String name = "gqs-" + UUID.randomUUID().toString().substring(0, 8);
    active = name;
    try {
      updateDatabase(name);
      int filesCopied = copy.copySources(name, sources, settings.image(), PREPARATION);
      return new Scan(docker.run(trivyArguments(name), SCAN_TIMEOUT), filesCopied);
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

  /**
   * La base est à GQS, jamais au dépôt : ce conteneur n'a aucune donnée du dépôt, seulement le réseau. Le volume est
   * d'abord donné à l'utilisateur de Trivy, par un conteneur sans réseau.
   */
  void updateDatabase(String name) {
    copy.require("run", "--rm", "--name", name + "-trivy-owner", "--network", "none", "--user", "0",
        "--cap-drop", "ALL", "--cap-add", "CHOWN", "--security-opt", "no-new-privileges", "--read-only",
        "--volume", settings.cacheVolume() + ":" + CACHE, "--entrypoint", "chown", settings.image(), USER, CACHE);
    StepResult update = docker.run(databaseArguments(name), DATABASE_TIMEOUT);
    if (update.timedOut()) {
      throw new AnalysisException("La mise à jour de la base de vulnérabilités de Trivy a dépassé sa durée maximale."
          + " Vérifiez l'accès au réseau, puis recommencez.");
    }
    if (!update.succeeded()) {
      throw new AnalysisException("La base de vulnérabilités de Trivy n'a pas pu être mise à jour"
          + " (code " + update.exitCode() + "). Vérifiez l'accès au réseau, puis recommencez.");
    }
  }

  private List<String> databaseArguments(String name) {
    return List.of("run", "--rm", "--name", name + "-trivy-db", "--user", USER,
        "--cap-drop", "ALL", "--security-opt", "no-new-privileges", "--read-only",
        // La base compressée (environ 150 Mo) passe par /tmp avant d'être dépliée dans le volume.
        "--tmpfs", "/tmp:size=1g", "--env", "HOME=/tmp",
        "--memory", limits.memory(), "--memory-swap", limits.memory(),
        "--cpus", String.valueOf(limits.cpus()), "--pids-limit", String.valueOf(limits.processes()),
        "--volume", settings.cacheVolume() + ":" + CACHE, settings.image(),
        "image", "--download-db-only", "--cache-dir", CACHE, "--quiet");
  }

  private List<String> trivyArguments(String name) {
    List<String> arguments = new ArrayList<>(List.of("run", "--rm", "--name", name + "-trivy", "--init",
        "--user", USER, "--cap-drop", "ALL", "--security-opt", "no-new-privileges",
        "--read-only", "--tmpfs", "/tmp:size=256m", "--env", "HOME=/tmp",
        "--memory", limits.memory(), "--memory-swap", limits.memory(),
        "--cpus", String.valueOf(limits.cpus()), "--pids-limit", String.valueOf(limits.processes()),
        "--network", "none", "--volume", copy.volume(name) + ":/scan:ro",
        "--volume", settings.cacheVolume() + ":" + CACHE + ":ro", settings.image()));
    arguments.addAll(List.of("fs", "--cache-dir", CACHE, "--quiet", "--skip-db-update", "--skip-java-db-update",
        "--offline-scan", "--scanners", "vuln", "--severity", "HIGH,CRITICAL",
        "--config", "/scan/trivy.yaml", "--ignorefile", "/scan/empty",
        "--format", "template", "--template", "@/scan/report.tpl",
        "--exit-code", String.valueOf(VULNERABILITIES_FOUND), SourceCopy.SOURCES));
    return arguments;
  }

  void destroy(String name) {
    copy.destroy(name, name + "-trivy", name + "-trivy-db", name + "-trivy-owner");
  }

  /** Ce que Trivy a rendu, et combien de fichiers on lui a donnés. */
  record Scan(StepResult result, int filesCopied) {
  }
}
