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
package com.kycox.gqs.adapters.docker;

import com.kycox.gqs.adapters.home.GqsHome;
import com.kycox.gqs.adapters.home.HomeIdentifier;
import com.kycox.gqs.adapters.program.Runner;
import com.kycox.gqs.core.SandboxException;
import com.kycox.gqs.core.StepResult;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Le ménage de ce que GQS a laissé dans Docker, après un arrêt brutal ou une panne de Docker. Un objet n'est supprimé
 * que si ses étiquettes disent qu'il vient de ce dossier de GQS et que son créateur est, sans aucun doute, fini ou ce
 * programme lui-même : un worker vit longtemps, ses propres restes n'attendent pas sa fin (D62). Son nom n'est jamais
 * regardé : un objet sans étiquette, même nommé {@code gqs-…}, est gardé.
 */
public final class DockerLeftovers {

  private static final Duration TIMEOUT = Duration.ofMinutes(1);
  /** Identifiant, numéro et heure de démarrage du créateur. Toute autre ligne est ignorée. */
  private static final Pattern LINE = Pattern.compile("([A-Za-z0-9][A-Za-z0-9_.-]*)\\|([0-9]{1,18})\\|(\\S+)");

  /** Dans l'ordre de suppression : un réseau ou un volume encore pris par un conteneur ne peut pas l'être. */
  private enum Kind {
    CONTAINERS("conteneurs", List.of("ps", "--all"), "{{.ID}}", List.of("rm", "--force", "--volumes")),
    NETWORKS("réseaux", List.of("network", "ls"), "{{.ID}}", List.of("network", "rm")),
    VOLUMES("volumes", List.of("volume", "ls"), "{{.Name}}", List.of("volume", "rm"));

    private final String label;
    private final List<String> listing;
    private final String identifier;
    private final List<String> removal;

    Kind(String label, List<String> listing, String identifier, List<String> removal) {
      this.label = label;
      this.listing = listing;
      this.identifier = identifier;
      this.removal = removal;
    }
  }

  private final DockerCli docker;
  private final Path identifierFile;
  private final Consumer<String> messages;

  DockerLeftovers(DockerCli docker, Path identifierFile, Consumer<String> messages) {
    this.docker = docker;
    this.identifierFile = identifierFile;
    this.messages = messages;
  }

  /** @param messages reçoit ce qui a été supprimé, et ce qui n'a pas pu l'être */
  public static DockerLeftovers create(Consumer<String> messages) {
    return new DockerLeftovers(new ProcessDockerCli(List.of("docker")), GqsHome.identifierFile(), messages);
  }

  /**
   * À lancer entre deux analyses, sous le verrou d'analyse : les objets de ce programme sont supprimés aussi. Un ménage
   * impossible n'empêche pas de travailler : un avertissement suffit.
   */
  public void remove() {
    Optional<String> home = HomeIdentifier.readOrCreate(identifierFile);
    if (home.isEmpty()) {
      messages.accept("Avertissement : pas de ménage des restes Docker, identifiant illisible ou abîmé : supprimez "
          + identifierFile + ", un nouveau sera créé.");
      return;
    }
    Map<Kind, Integer> removed = new EnumMap<>(Kind.class);
    try {
      removeAbandoned(home.get(), removed);
    } catch (SandboxException e) {
      messages.accept("Avertissement : ménage des restes Docker arrêté : " + e.getMessage());
    }
    if (!removed.isEmpty()) {
      messages.accept("Docker : restes d'une analyse précédente supprimés (" + summary(removed) + ").");
    }
  }

  /** @param removed rempli au fur et à mesure : ce qui est supprimé avant une panne de Docker est annoncé aussi */
  private void removeAbandoned(String home, Map<Kind, Integer> removed) {
    for (Kind kind : Kind.values()) {
      for (String identifier : abandoned(kind, home)) {
        if (remove(kind, identifier)) {
          removed.merge(kind, 1, Integer::sum);
        }
      }
    }
  }

  private static String summary(Map<Kind, Integer> removed) {
    return removed.entrySet().stream().map(entry -> entry.getKey().label + " : " + entry.getValue())
        .collect(Collectors.joining(", "));
  }

  private List<String> abandoned(Kind kind, String home) {
    List<String> arguments = new ArrayList<>(kind.listing);
    arguments.addAll(List.of("--filter", "label=" + Owner.HOME_LABEL + "=" + home, "--format",
        kind.identifier + "|" + label(Owner.PID_LABEL) + "|" + label(Owner.STARTED_LABEL)));
    StepResult listing = run(arguments, String.join(" ", kind.listing));
    if (!listing.succeeded()) {
      throw new SandboxException(
          "docker " + String.join(" ", kind.listing) + " a échoué : " + listing.output().strip(), null);
    }
    return listing.output().lines().map(String::strip).map(LINE::matcher).filter(Matcher::matches)
        .filter(line -> isLeftover(line.group(2), line.group(3))).map(line -> line.group(1)).toList();
  }

  /** Un Docker qui ne répond plus arrête tout le ménage : attendre autant pour chaque objet n'aiderait pas. */
  private StepResult run(List<String> arguments, String shownCommand) {
    StepResult result = docker.run(arguments, TIMEOUT);
    if (result.timedOut()) {
      throw new SandboxException(
          "docker " + shownCommand + " n'a pas répondu en " + TIMEOUT.toSeconds() + " secondes", null);
    }
    return result;
  }

  private static String label(String name) {
    return "{{.Label \"" + name + "\"}}";
  }

  private static boolean isLeftover(String pid, String startedAt) {
    try {
      Runner creator = new Runner(Long.parseLong(pid), Instant.parse(startedAt));
      return creator.isGone() || creator.isCurrent();
    } catch (DateTimeParseException damaged) {
      return false;
    }
  }

  private boolean remove(Kind kind, String identifier) {
    List<String> arguments = new ArrayList<>(kind.removal);
    arguments.add(identifier);
    String command = String.join(" ", arguments);
    StepResult removal = run(arguments, command);
    if (!removal.succeeded()) {
      messages.accept("Avertissement : docker " + command + " a échoué : " + removal.output().strip());
    }
    return removal.succeeded();
  }
}
