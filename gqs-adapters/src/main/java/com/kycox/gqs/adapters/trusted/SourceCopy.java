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
package com.kycox.gqs.adapters.trusted;

import com.kycox.gqs.adapters.docker.DockerCli;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.StepResult;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * La copie des sources d'origine dans un volume neuf, pour un outil de confiance (Gitleaks, Trivy). Un conteneur sans
 * réseau, sans droit Linux sauf ceux qu'il faut pour retirer des fichiers et les donner à l'utilisateur de l'outil,
 * reçoit la copie du clone et lance le script de préparation de l'outil. Ce script écrit en dernière ligne le nombre de
 * fichiers copiés : une copie vide ne doit pas passer pour « rien trouvé ».
 */
public final class SourceCopy {

  private static final Duration SETUP_TIMEOUT = Duration.ofMinutes(10);
  /** Un nombre de fichiers : des chiffres seulement, pas de taille démesurée. */
  private static final Pattern FILE_COUNT = Pattern.compile("[0-9]{1,9}");
  /** Où l'outil voit le volume, dans le conteneur. */
  public static final String ROOT = "/scan";
  /** Où il voit les sources. */
  public static final String SOURCES = ROOT + "/src";

  private final DockerCli docker;
  private final ResourceLimits limits;
  private final Consumer<String> warnings;
  private final String tool;
  private final String suffix;

  /**
   * @param tool nom de l'outil, pour les messages d'échec
   * @param suffix suffixe court des volumes et conteneurs, pour les reconnaître (le volume finit par ce suffixe, le
   *     conteneur de copie par ce suffixe suivi de {@code copy})
   */
  public SourceCopy(DockerCli docker, ResourceLimits limits, Consumer<String> warnings, String tool, String suffix) {
    this.docker = docker;
    this.limits = limits;
    this.warnings = warnings;
    this.tool = tool;
    this.suffix = suffix;
  }

  /**
   * @param name nom de cette recherche (ses volumes et conteneurs en dérivent)
   * @param sources le clone figé
   * @param image image de l'outil, qui sert aussi de conteneur de copie (elle doit avoir {@code sh})
   * @param preparation script lancé dans le conteneur de copie, sans réseau ; son dernier mot est le nombre de fichiers
   * @return le nombre de fichiers copiés
   * @throws AnalysisException Docker n'a pas pu préparer la copie
   */
  public int copySources(String name, Path sources, String image, String preparation) {
    require("volume", "create", volume(name));
    // Root, mais sans réseau et avec seulement les droits qu'il faut pour retirer des fichiers et les donner.
    require("create", "--name", container(name), "--network", "none", "--user", "0",
        "--cap-drop", "ALL", "--cap-add", "CHOWN", "--cap-add", "DAC_OVERRIDE", "--cap-add", "FOWNER",
        "--security-opt", "no-new-privileges",
        "--memory", limits.memory(), "--memory-swap", limits.memory(),
        "--pids-limit", String.valueOf(limits.processes()),
        "--volume", volume(name) + ":" + ROOT, "--entrypoint", "sh", image, "-c", preparation);
    require("cp", sources.toAbsolutePath() + "/.", container(name) + ":" + SOURCES);
    int filesCopied = countFiles(require("start", "--attach", container(name)));
    require("rm", "--volumes", container(name));
    return filesCopied;
  }

  /** Lance une commande Docker qui doit réussir. */
  public StepResult require(String... arguments) {
    StepResult result = docker.run(List.of(arguments), SETUP_TIMEOUT);
    if (!result.succeeded()) {
      // La sortie de Docker peut citer des noms de fichiers du dépôt : elle n'est pas reprise.
      throw new AnalysisException(tool + " impossible à préparer (docker " + arguments[0] + ", code "
          + result.exitCode() + ").");
    }
    return result;
  }

  /** Détruit les conteneurs donnés et le volume, même en cas d'échec : un reste n'est qu'un avertissement. */
  public void destroy(String name, String... toolContainers) {
    for (String toolContainer : toolContainers) {
      remove("rm", "--force", "--volumes", toolContainer);
    }
    remove("rm", "--force", "--volumes", container(name));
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

  /** Le dernier mot de la préparation : un entier. Autre chose, c'est que la préparation n'a pas fait ce qu'on croit. */
  private int countFiles(StepResult preparation) {
    String last = preparation.output().lines().map(String::strip).filter(line -> !line.isEmpty())
        .reduce((first, second) -> second).orElse("");
    if (!FILE_COUNT.matcher(last).matches()) {
      throw new AnalysisException(tool + " impossible à préparer : nombre de fichiers copiés illisible.");
    }
    return Integer.parseInt(last);
  }

  /** Le volume de cette recherche, monté chez l'outil. */
  public String volume(String name) {
    return name + "-" + suffix;
  }

  private String container(String name) {
    return name + "-" + suffix + "copy";
  }
}
