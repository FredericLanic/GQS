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
package com.kycox.gqs.adapters.sonar;

import com.kycox.gqs.adapters.docker.DockerCli;
import com.kycox.gqs.adapters.sandbox.DockerBuildOutputs;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.AnalysisRequest;
import com.kycox.gqs.core.BuildOutputs;
import com.kycox.gqs.core.StepResult;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Le conteneur de confiance : le seul à recevoir le jeton Sonar. Il lance le scanner sur une copie neuve des sources
 * d'origine (sans {@code .git} ni {@code sonar-project.properties}) et lit, en lecture seule, ce que le build a produit.
 * Son réseau ne mène qu'à Sonar ; il n'a ni droit Linux, ni système en écriture, ni durée illimitée.
 */
final class SonarScannerContainer {

  private static final Duration SETUP_TIMEOUT = Duration.ofMinutes(10);
  private static final Duration SCAN_TIMEOUT = Duration.ofMinutes(20);
  private static final String USER = "1000:1000";
  /** Le nom que le scanner lit dans son environnement. */
  private static final String SCANNER_VARIABLE = "SONAR_TOKEN";

  /**
   * Le script de préparation, lancé sans réseau. Le tsconfig de GQS et les noms des modules web (déjà contrôlés)
   * passent en arguments (« $1 », puis « $@ »), jamais dans le texte du script. Les rapports de couverture du build
   * sont coupés à 8 Mio, privés des fichiers hors du dépôt ({@code SF:} absolu ou avec {@code ..}), et leurs chemins
   * reçoivent le dossier de leur module.
   */
  private static final String PREPARATION = "rm -rf /scan/src/.git /scan/src/sonar-project.properties"
      + " && : > /scan/empty.properties && printf '%s' \"$1\" > /scan/tsconfig.gqs.json && shift && : > /scan/lcov.info"
      + " && for m in \"$@\"; do for f in coverage/lcov.info target/coverage/lcov.info; do"
      + " if [ \"$m\" = . ]; then p=/build/src/$f; prefix=; else p=/build/src/$m/$f; prefix=$m/; fi;"
      + " if [ -f \"$p\" ] && [ ! -L \"$p\" ]; then head -c 8388608 \"$p\""
      + " | sed -e '/^SF:\\//,/^end_of_record/d' -e '/^SF:.*\\.\\./,/^end_of_record/d' -e \"s|^SF:|SF:$prefix|\""
      + " >> /scan/lcov.info && echo >> /scan/lcov.info; fi; done; done"
      + " && chown -R " + USER + " /scan";

  private final DockerCli docker;
  private final SonarSettings settings;
  private final SonarToken token;
  private final ResourceLimits limits;
  private final Consumer<String> warnings;
  private volatile String active;

  SonarScannerContainer(DockerCli docker, SonarSettings settings, SonarToken token, ResourceLimits limits,
      Consumer<String> warnings) {
    this.docker = docker;
    this.settings = settings;
    this.token = token;
    this.limits = limits;
    this.warnings = warnings;
  }

  /**
   * Lance le scanner et attend sa fin ; détruit ensuite tout ce qu'il a créé, même en cas d'échec.
   *
   * @throws AnalysisException le build n'est pas celui d'un bac à sable Docker, ou Docker n'a pas pu préparer le scanner
   */
  StepResult scan(AnalysisRequest request) {
    String name = "gqs-" + UUID.randomUUID().toString().substring(0, 8);
    active = name;
    try {
      copySources(name, request.sources(), settings.scannerImage(), request.webModules(),
          buildVolume(request.outputs()));
      return docker.run(scannerArguments(name, request, buildVolume(request.outputs())),
          Map.of(SCANNER_VARIABLE, token.value()), SCAN_TIMEOUT);
    } finally {
      destroy(name);
      active = null;
    }
  }

  /** Détruit le scanner en cours, quand la commande est interrompue (Ctrl+C). Sans effet sinon. */
  void cancel() {
    String name = active;
    if (name != null) {
      destroy(name);
    }
  }

  private static String buildVolume(BuildOutputs outputs) {
    if (outputs instanceof DockerBuildOutputs docker) {
      return docker.volume();
    }
    throw new AnalysisException("Ce scanner ne lit que le volume d'un bac à sable Docker.");
  }

  /**
   * Les fichiers copiés appartiennent à root : un conteneur sans réseau les donne à l'utilisateur du scanner.
   * L'image du scanner n'a pas {@code find} : seuls le {@code .git} et le {@code sonar-project.properties} de la racine
   * sont retirés. Ceux des sous-dossiers ne sont jamais lus (aucun module Sonar n'est déclaré), et le clone de GQS ne
   * contient pas de lien symbolique (G4).
   */
  void copySources(String name, Path sources, String image, List<String> webModules, String buildVolume) {
    require("volume", "create", volume(name));
    List<String> create = new ArrayList<>(List.of("create", "--name", copy(name), "--network", "none", "--user", "0",
        "--volume", volume(name) + ":/scan", "--volume", buildVolume + ":" + SonarProperties.BUILD + ":ro",
        "--entrypoint", "sh", image, "-c", PREPARATION, "sh", SonarProperties.tsconfigJson(webModules)));
    create.addAll(webModules);
    require(create.toArray(String[]::new));
    require("cp", sources.toAbsolutePath() + "/.", copy(name) + ":/scan/src");
    require("start", "--attach", copy(name));
    require("rm", "--volumes", copy(name));
  }

  private List<String> scannerArguments(String name, AnalysisRequest request, String buildVolume) {
    List<String> arguments = new ArrayList<>(List.of("run", "--rm", "--name", name + "-scanner", "--init",
        "--user", USER, "--cap-drop", "ALL", "--security-opt", "no-new-privileges",
        "--read-only", "--tmpfs", "/tmp:exec,size=1g",
        "--memory", limits.memory(), "--memory-swap", limits.memory(),
        "--cpus", String.valueOf(limits.cpus()), "--pids-limit", String.valueOf(limits.processes()),
        "--network", settings.network(),
        "--volume", volume(name) + ":/scan:ro", "--volume", buildVolume + ":" + SonarProperties.BUILD + ":ro",
        "--workdir", SonarProperties.SOURCES, "--env", "SONAR_USER_HOME=/tmp/sonar-home",
        // Sans valeur : Docker la prend dans l'environnement de la commande, elle ne figure dans aucun argument.
        "--env", SCANNER_VARIABLE));
    arguments.add(settings.scannerImage());
    arguments.addAll(SonarProperties.arguments(request, settings.scannerHostUrl()));
    return arguments;
  }

  private void require(String... arguments) {
    StepResult result = docker.run(List.of(arguments), SETUP_TIMEOUT);
    if (!result.succeeded()) {
      throw new AnalysisException("Scanner impossible à préparer (docker " + arguments[0] + ") : "
          + result.output().strip());
    }
  }

  void destroy(String name) {
    remove("rm", "--force", "--volumes", name + "-scanner");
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
    return name + "-scan";
  }

  private static String copy(String name) {
    return name + "-scancopy";
  }
}
