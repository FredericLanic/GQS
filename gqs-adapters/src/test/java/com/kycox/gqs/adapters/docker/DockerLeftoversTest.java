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

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.adapters.program.Runner;
import com.kycox.gqs.core.SandboxException;
import com.kycox.gqs.core.StepResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DockerLeftoversTest {

  private static final String HOME = "2f1c0a52-7c1e-4b57-9a43-0d6e8b1f2a3c";
  private static final Runner CURRENT = Runner.current();
  /** Le numéro d'un programme vivant, mais avec une autre heure de démarrage : son ancien porteur est fini. */
  private static final Runner GONE = new Runner(CURRENT.pid(), CURRENT.startedAt().minusSeconds(3600));

  private final Map<String, StepResult> answers = new LinkedHashMap<>();
  private final List<String> commands = new ArrayList<>();
  private final List<String> messages = new ArrayList<>();

  @TempDir
  private Path folder;
  private Path identifierFile;
  private DockerLeftovers leftovers;

  @BeforeEach
  void useAKnownHome() throws IOException {
    identifierFile = Files.writeString(folder.resolve("home.id"), HOME);
    leftovers = new DockerLeftovers((arguments, environment, timeout) -> answer(String.join(" ", arguments)),
        identifierFile, messages::add);
  }

  private StepResult answer(String command) {
    commands.add(command);
    return answers.entrySet().stream().filter(answer -> command.startsWith(answer.getKey())).findFirst()
        .map(Map.Entry::getValue).orElse(new StepResult(0, false, ""));
  }

  @Test
  void removesContainersThenNetworksThenVolumesOfADeadProgram() {
    lists("ps", line("c1", GONE), line("c2", GONE));
    lists("network ls", line("n1", GONE));
    lists("volume ls", line("gqs-1-work", GONE));

    leftovers.remove();

    assertThat(removals()).containsExactly("rm --force --volumes c1", "rm --force --volumes c2", "network rm n1",
        "volume rm gqs-1-work");
    assertThat(messages).containsExactly("Docker : restes d'une analyse précédente supprimés"
        + " (conteneurs : 2, réseaux : 1, volumes : 1).");
  }

  @Test
  void removesWhatThisProgramLeftBehindWithoutWaitingForItsEnd() {
    lists("ps", line("mine", CURRENT), line("other", anotherLivingProgram()));

    leftovers.remove();

    assertThat(removals()).containsExactly("rm --force --volumes mine");
  }

  @Test
  void asksOnlyForTheObjectsOfItsOwnHome() {
    leftovers.remove();

    assertThat(commands).hasSize(3).allMatch(command -> command.contains("--filter label=com.kycox.gqs.home=" + HOME + " "));
    assertThat(messages).isEmpty();
  }

  @Test
  void keepsWhatItIsNotSureAbout() {
    lists("ps", line("alive", anotherLivingProgram()), line("unknown", new Runner(CURRENT.pid(), Instant.EPOCH)), "nopid||" + GONE.startedAt(),
        "nostart|" + GONE.pid() + "|", "damaged|" + GONE.pid() + "|hier", "--all|" + GONE.pid() + "|" + GONE.startedAt(),
        "WARNING: un message de Docker", "|" + GONE.pid() + "|" + GONE.startedAt());

    leftovers.remove();

    assertThat(removals()).isEmpty();
    assertThat(messages).isEmpty();
  }

  @Test
  void goesOnWhenAnObjectCannotBeRemoved() {
    lists("ps", line("c1", GONE), line("c2", GONE));
    answers.put("rm --force --volumes c1", new StepResult(1, false, "occupé\n"));

    leftovers.remove();

    assertThat(messages).containsExactly("Avertissement : docker rm --force --volumes c1 a échoué : occupé",
        "Docker : restes d'une analyse précédente supprimés (conteneurs : 1).");
  }

  @Test
  void stopsAtTheFirstListingThatFails() {
    answers.put("ps", new StepResult(1, false, "Docker ne répond pas"));

    leftovers.remove();

    assertThat(commands).hasSize(1);
    assertThat(messages).containsExactly(
        "Avertissement : ménage des restes Docker arrêté : docker ps --all a échoué : Docker ne répond pas");
  }

  @Test
  void stopsAtTheFirstListingThatLastsTooLong() {
    answers.put("ps", new StepResult(137, true, ""));

    leftovers.remove();

    assertThat(commands).hasSize(1);
    assertThat(messages).containsExactly("Avertissement : ménage des restes Docker arrêté : docker ps --all n'a pas"
        + " répondu en 60 secondes");
  }

  @Test
  void stopsAtTheFirstRemovalThatLastsTooLongAndSaysWhatWasRemoved() {
    lists("ps", line("c1", GONE), line("c2", GONE), line("c3", GONE));
    answers.put("rm --force --volumes c2", new StepResult(137, true, ""));

    leftovers.remove();

    assertThat(commands).hasSize(3).last().isEqualTo("rm --force --volumes c2");
    assertThat(messages).containsExactly("Avertissement : ménage des restes Docker arrêté : docker rm --force"
        + " --volumes c2 n'a pas répondu en 60 secondes",
        "Docker : restes d'une analyse précédente supprimés (conteneurs : 1).");
  }

  @Test
  void removesNothingWhenItsHomeIsUnknown() throws IOException {
    Files.writeString(identifierFile, "abîmé");
    lists("ps", line("c1", GONE));

    leftovers.remove();

    assertThat(commands).isEmpty();
    assertThat(messages).containsExactly("Avertissement : pas de ménage des restes Docker, identifiant illisible ou"
        + " abîmé : supprimez " + identifierFile + ", un nouveau sera créé.");
  }

  @Test
  void onlyWarnsWithoutDocker() {
    new DockerLeftovers((arguments, environment, timeout) -> {
      throw new SandboxException("La commande docker ne peut pas être lancée", null);
    }, identifierFile, messages::add).remove();

    assertThat(messages).singleElement().asString().contains("ménage des restes Docker arrêté");
  }

  /** Celui qui a lancé les tests. */
  private static Runner anotherLivingProgram() {
    ProcessHandle parent = ProcessHandle.current().parent().orElseThrow();
    return new Runner(parent.pid(), parent.info().startInstant().orElseThrow());
  }

  private void lists(String command, String... lines) {
    answers.put(command, new StepResult(0, false, String.join("\n", lines) + "\n"));
  }

  private static String line(String identifier, Runner owner) {
    return identifier + "|" + owner.pid() + "|" + owner.startedAt();
  }

  private List<String> removals() {
    return commands.stream().filter(command -> !command.contains("--filter")).toList();
  }
}
