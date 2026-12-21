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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.core.SandboxException;
import com.kycox.gqs.core.StepResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Le lanceur est essayé avec le programme {@code java} du poste, à la place de {@code docker}. */
class ProcessDockerCliTest {

  private static final Duration ONE_MINUTE = Duration.ofMinutes(1);

  private final DockerCli java =
      new ProcessDockerCli(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString()));

  @Test
  void returnsTheExitCodeAndTheOutput() {
    StepResult result = java.run(List.of("-version"), ONE_MINUTE);

    assertThat(result.succeeded()).isTrue();
    assertThat(result.output()).contains("version");
  }

  @Test
  void returnsTheExitCodeOfAFailure() {
    StepResult result = java.run(List.of("--no-such-option"), ONE_MINUTE);

    assertThat(result.exitCode()).isNotZero();
    assertThat(result.timedOut()).isFalse();
  }

  @Test
  void passesEveryArgumentUnchanged(@TempDir Path directory) throws IOException {
    Path program = Files.writeString(directory.resolve("Echo.java"), """
        class Echo { public static void main(String[] a) { for (String s : a) System.out.println('[' + s + ']'); } }
        """);
    List<String> arguments = List.of("echo \"$HOME\" && true", "a\\\"b", "say \"end\\", "\"all\"", "plain\\");
    List<String> command = new ArrayList<>(List.of(program.toString()));
    command.addAll(arguments);

    StepResult result = java.run(command, ONE_MINUTE);

    assertThat(result.output().lines())
        .containsExactlyElementsOf(arguments.stream().map(argument -> '[' + argument + ']').toList());
  }

  @Test
  void addsTheEnvironmentOfTheCommandWithoutPuttingItInTheArguments(@TempDir Path directory) throws IOException {
    Path program = Files.writeString(directory.resolve("Env.java"), """
        class Env { public static void main(String[] a) { System.out.println("[" + System.getenv("GQS_TEST_SECRET") + "]"); } }
        """);

    StepResult result = java.run(List.of(program.toString()), Map.of("GQS_TEST_SECRET", "valeur"), ONE_MINUTE);

    assertThat(result.output().strip()).isEqualTo("[valeur]");
  }

  @Test
  void quotesForWindowsOnlyWhatHoldsAQuote() {
    assertThat(ProcessDockerCli.quoteForWindows("a b\\")).isEqualTo("a b\\");
    assertThat(ProcessDockerCli.quoteForWindows("say \"hi\"")).isEqualTo("\"say \\\"hi\\\"\"");
  }

  @Test
  void stopsACommandThatLastsTooLong(@TempDir Path directory) throws IOException {
    Path program = Files.writeString(directory.resolve("Sleep.java"),
        "class Sleep { public static void main(String[] a) throws Exception { Thread.sleep(60_000); } }");

    StepResult result = java.run(List.of(program.toString()), Duration.ofSeconds(1));

    assertThat(result.timedOut()).isTrue();
  }

  @Test
  void saysThatDockerCannotBeStarted() {
    DockerCli missing = new ProcessDockerCli(List.of("no-such-program-for-gqs"));
    List<String> arguments = List.of("info");

    assertThatThrownBy(() -> missing.run(arguments, ONE_MINUTE))
        .isInstanceOf(SandboxException.class)
        .hasCauseInstanceOf(IOException.class);
  }

  @Test
  void keepsTheInterruptionForTheCaller() {
    Thread.currentThread().interrupt();
    List<String> arguments = List.of("-version");

    assertThatThrownBy(() -> java.run(arguments, ONE_MINUTE)).isInstanceOf(SandboxException.class);
    assertThat(Thread.interrupted()).isTrue();
  }
}
