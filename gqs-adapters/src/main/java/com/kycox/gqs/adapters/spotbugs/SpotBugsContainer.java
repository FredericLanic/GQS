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
package com.kycox.gqs.adapters.spotbugs;

import com.kycox.gqs.adapters.docker.DockerCli;
import com.kycox.gqs.adapters.sandbox.DockerBuildOutputs;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.BuildOutputs;
import com.kycox.gqs.core.StepResult;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Le conteneur de confiance de SpotBugs. Il n'a ni réseau, ni droit Linux, ni système en écriture, et ne voit que le
 * volume du build, en lecture seule : les classes compilées et les bibliothèques téléchargées. Il ne reçoit ni les sources
 * ni aucun jeton. Rien de ce que le dépôt contient ne règle l'outil : le filtre est écrit par GQS, et un fichier de
 * réglages du dépôt n'est jamais lu.
 */
final class SpotBugsContainer {

  private static final Duration SETUP_TIMEOUT = Duration.ofMinutes(2);
  private static final Duration SCAN_TIMEOUT = Duration.ofMinutes(30);
  private static final String USER = "1000:1000";
  private static final String BUILD = "/build";

  /**
   * Le script, sans aucune valeur venue du dépôt. Le filtre ne garde que la catégorie sécurité ; les classes sont les
   * dossiers {@code target/classes} du build (pas les tests), les bibliothèques sont celles que le build a téléchargées.
   * Les dossiers passent par un fichier, en un seul lancement de SpotBugs, jamais par le texte du script. Le rapport est réduit à ses lignes utiles :
   * les problèmes, leur ligne principale et le résumé. Le code de sortie est celui de SpotBugs.
   */
  private static final String SCRIPT =
      "printf '%s' '<FindBugsFilter><Match><Bug category=\"SECURITY\"/></Match></FindBugsFilter>' > /tmp/filter.xml"
          + " && find " + BUILD + "/home/.m2/repository -name '*.jar' > /tmp/aux.txt 2>/dev/null; "
          + "find " + BUILD + "/src -type d -path '*/target/classes' > /tmp/classes.txt 2>/dev/null; "
          + "status=0; if [ -s /tmp/classes.txt ]; then java -Xmx2g -cp '/opt/spotbugs/lib/*' edu.umd.cs.findbugs.FindBugs2"
          + " -pluginList /opt/spotbugs/findsecbugs.jar -medium -quiet -xml:withMessages -include /tmp/filter.xml"
          + " -auxclasspathFromFile /tmp/aux.txt -analyzeFromFile /tmp/classes.txt -output /tmp/out.xml > /dev/null 2>&1; status=$?; fi; "
          + "[ -f /tmp/out.xml ] && grep -E '<BugInstance |<FindBugsSummary |^ *<SourceLine .*primary=\"true\"'"
          + " /tmp/out.xml; exit $status";

  private final DockerCli docker;
  private final SpotBugsSettings settings;
  private final ResourceLimits limits;
  private final Consumer<String> warnings;
  private volatile String active;

  SpotBugsContainer(DockerCli docker, SpotBugsSettings settings, ResourceLimits limits, Consumer<String> warnings) {
    this.docker = docker;
    this.settings = settings;
    this.limits = limits;
    this.warnings = warnings;
  }

  /**
   * Lance SpotBugs sur ce que le build a produit et attend sa fin ; détruit ensuite le conteneur, même en cas d'échec.
   *
   * @throws AnalysisException le build n'est pas celui d'un bac à sable Docker, ou l'image n'existe pas
   */
  StepResult scan(BuildOutputs outputs) {
    String volume = buildVolume(outputs);
    requireImage();
    String name = "gqs-" + UUID.randomUUID().toString().substring(0, 8) + "-spotbugs";
    active = name;
    try {
      return docker.run(arguments(name, volume), SCAN_TIMEOUT);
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

  private static String buildVolume(BuildOutputs outputs) {
    if (outputs instanceof DockerBuildOutputs docker) {
      return docker.volume();
    }
    throw new AnalysisException("Cette recherche ne lit que le volume d'un bac à sable Docker.");
  }

  /** L'image se construit à la main : son absence se dit en clair, avec la commande. */
  private void requireImage() {
    if (!docker.run(List.of("image", "inspect", settings.image()), SETUP_TIMEOUT).succeeded()) {
      throw new AnalysisException("L'image " + settings.image() + " n'existe pas. Construisez-la une fois : docker build"
          + " -t " + settings.image() + " infra/spotbugs");
    }
  }

  private List<String> arguments(String name, String volume) {
    return List.of("run", "--rm", "--name", name, "--init", "--user", USER,
        "--cap-drop", "ALL", "--security-opt", "no-new-privileges", "--read-only",
        "--tmpfs", "/tmp:size=512m", "--env", "HOME=/tmp",
        "--memory", limits.memory(), "--memory-swap", limits.memory(),
        "--cpus", String.valueOf(limits.cpus()), "--pids-limit", String.valueOf(limits.processes()),
        "--network", "none", "--volume", volume + ":" + BUILD + ":ro",
        "--entrypoint", "sh", settings.image(), "-c", SCRIPT);
  }

  void destroy(String name) {
    StepResult result = docker.run(List.of("rm", "--force", "--volumes", name), SETUP_TIMEOUT);
    // « No such container » est le cas normal : --rm l'a déjà détruit.
    if (!result.succeeded() && !result.output().contains("No such container")) {
      warnings.accept("Avertissement : docker rm " + name + " a échoué : " + result.output().strip());
    }
  }
}
