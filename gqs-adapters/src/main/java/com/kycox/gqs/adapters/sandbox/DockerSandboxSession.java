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
package com.kycox.gqs.adapters.sandbox;

import com.kycox.gqs.adapters.docker.DockerCli;
import com.kycox.gqs.core.BuildStep;
import com.kycox.gqs.core.NetworkAccess;
import com.kycox.gqs.core.SandboxException;
import com.kycox.gqs.core.SandboxSession;
import com.kycox.gqs.core.StepResult;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Un bac à sable ouvert. Tous ses objets Docker portent son nom.
 * Il peut être détruit depuis un autre fil, quand la commande est interrompue : la destruction attend la fin de la
 * commande de préparation en cours, et plus rien n'est créé ensuite.
 */
final class DockerSandboxSession implements SandboxSession {

  static final String PROXY_IMAGE =
      "ubuntu/squid@sha256:6a097f68bae708cedbabd6188d68c7e2e7a38cedd05a176e1cc0ba29e3bbe029";

  private static final String PROXY_HOST = "gqs-proxy";
  private static final String PROXY_URL = "http://" + PROXY_HOST + ":3128";
  private static final String USER = "1000:1000";
  /** Le code de sortie de {@code docker run} quand Docker lui-même échoue. */
  private static final int DOCKER_FAILURE = 125;
  /** Assez long pour télécharger une image absente du poste. */
  private static final Duration SETUP_TIMEOUT = Duration.ofMinutes(10);

  private final DockerCli docker;
  private final String image;
  private final ResourceLimits limits;
  private final Consumer<String> warnings;
  private final String volume;
  private final String network;
  private final String proxy;
  private final String copy;
  private final String step;
  private final Path sources;
  private boolean prepared;
  private boolean created;
  private boolean closed;

  DockerSandboxSession(DockerCli docker, String name, Path sources, String image, ResourceLimits limits,
      Consumer<String> warnings) {
    this.docker = docker;
    this.sources = sources;
    this.image = image;
    this.limits = limits;
    this.warnings = warnings;
    this.volume = name + "-work";
    this.network = name + "-net";
    this.proxy = name + "-proxy";
    this.copy = name + "-copy";
    this.step = name + "-step";
  }

  @Override
  public DockerBuildOutputs outputs() {
    if (!prepared) {
      throw new SandboxException("Aucune étape n'a tourné : le bac à sable n'a rien produit.", null);
    }
    return new DockerBuildOutputs(volume);
  }

  /** Le réseau des étapes est fermé ; seul le proxy est aussi sur un réseau ouvert. */
  private void prepare() {
    require("volume", "create", volume);
    require("network", "create", "--internal", network);
    require("run", "--detach", "--name", proxy, "--memory", "256m", "--pids-limit", "256",
        "--security-opt", "no-new-privileges", "--env", "GQS_SQUID_CONF=" + proxyConfiguration(),
        "--entrypoint", "sh", PROXY_IMAGE, "-c",
        "printenv GQS_SQUID_CONF > /etc/squid/squid.conf && exec entrypoint.sh -f /etc/squid/squid.conf -NYC");
    require("network", "connect", "--alias", PROXY_HOST, network, proxy);
    require("exec", proxy, "bash", "-c",
        "for i in $(seq 100); do (</dev/tcp/127.0.0.1/3128) 2>/dev/null && exit 0; sleep 0.2; done; exit 1");
    // Les fichiers copiés appartiennent à root : un conteneur sans réseau les donne à l'utilisateur des étapes.
    require("create", "--name", copy, "--network", "none", "--user", "0", "--volume", volume + ":/work",
        "--entrypoint", "sh", image, "-c", "mkdir -p /work/home && chown -R " + USER + " /work");
    require("cp", sources.toAbsolutePath() + "/.", copy + ":/work/src");
    require("start", "--attach", copy);
    // --volumes : sans cela, les volumes anonymes que déclare une image restent sur le disque.
    require("rm", "--volumes", copy);
  }

  @Override
  public StepResult run(BuildStep buildStep) {
    synchronized (this) {
      ensureOpen();
    }
    if (!prepared) {
      prepare();
      prepared = true;
    }
    StepResult result = docker.run(runArguments(buildStep), buildStep.timeout());
    if (!result.timedOut() && result.exitCode() == DOCKER_FAILURE && !theStepItselfEndedWith(DOCKER_FAILURE)) {
      throw new SandboxException("Docker n'a pas pu lancer l'étape : " + result.output().strip(), null);
    }
    // Le conteneur reste après sa fin pour être interrogé, et arrêter la commande docker ne l'arrête pas.
    remove("rm", "--force", "--volumes", step);
    return result;
  }

  /**
   * Le code du dépôt peut finir le build avec le code dont Docker signale ses propres échecs : il se ferait passer pour
   * une panne. Docker le dit de l'extérieur du conteneur, où le dépôt ne peut rien.
   */
  private boolean theStepItselfEndedWith(int exitCode) {
    StepResult state = docker.run(
        List.of("container", "inspect", "--format", "{{.State.Status}} {{.State.ExitCode}}", step), SETUP_TIMEOUT);
    return state.succeeded() && state.output().strip().equals("exited " + exitCode);
  }

  private List<String> runArguments(BuildStep buildStep) {
    List<String> arguments = new ArrayList<>(List.of("run", "--name", step, "--init",
        "--user", USER, "--cap-drop", "ALL", "--security-opt", "no-new-privileges",
        "--read-only", "--tmpfs", "/tmp:exec,size=1g",
        "--memory", limits.memory(), "--memory-swap", limits.memory(),
        "--cpus", String.valueOf(limits.cpus()), "--pids-limit", String.valueOf(limits.processes()),
        "--volume", volume + ":/work", "--workdir", "/work/src", "--env", "HOME=/work/home"));
    if (buildStep.network() == NetworkAccess.DEPENDENCIES_ONLY) {
      arguments.addAll(List.of("--network", network));
      for (String variable : List.of("HTTP_PROXY", "HTTPS_PROXY", "http_proxy", "https_proxy")) {
        arguments.addAll(List.of("--env", variable + "=" + PROXY_URL));
      }
    } else {
      arguments.addAll(List.of("--network", "none"));
    }
    List<String> command = buildStep.command();
    arguments.addAll(List.of("--entrypoint", command.getFirst(), image));
    arguments.addAll(command.subList(1, command.size()));
    return arguments;
  }

  @Override
  public synchronized void close() {
    closed = true;
    if (!created) {
      return;
    }
    remove("rm", "--force", "--volumes", copy);
    remove("rm", "--force", "--volumes", step);
    remove("rm", "--force", "--volumes", proxy);
    remove("network", "rm", "--force", network);
    remove("volume", "rm", "--force", volume);
  }

  private void ensureOpen() {
    if (closed) {
      throw new SandboxException("Le bac à sable est déjà détruit.", null);
    }
  }

  /** La destruction attend la fin de cette commande : elle n'oublie ainsi rien de ce qui vient d'être créé. */
  private synchronized void require(String... arguments) {
    ensureOpen();
    created = true;
    StepResult result = docker.run(List.of(arguments), SETUP_TIMEOUT);
    if (!result.succeeded()) {
      throw new SandboxException("Bac à sable impossible à préparer (docker " + arguments[0] + ") : "
          + result.output().strip(), null);
    }
  }

  /** Un reste sur le disque ne change pas le résultat : un avertissement suffit. */
  private void remove(String... arguments) {
    StepResult result = docker.run(List.of(arguments), SETUP_TIMEOUT);
    if (!result.succeeded()) {
      warnings.accept("Avertissement : docker " + String.join(" ", arguments) + " a échoué : "
          + result.output().strip());
    }
  }

  private static String proxyConfiguration() {
    try (InputStream resource = DockerSandboxSession.class.getResourceAsStream("/sandbox/squid.conf")) {
      return new String(Objects.requireNonNull(resource).readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
