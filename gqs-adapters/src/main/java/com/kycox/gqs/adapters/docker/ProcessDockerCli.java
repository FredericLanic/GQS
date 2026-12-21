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

import com.kycox.gqs.core.SandboxException;
import com.kycox.gqs.core.StepResult;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** Lance la commande {@code docker} du poste. Les arguments sont transmis tels quels, sans shell. */
public final class ProcessDockerCli implements DockerCli {

  private static final int KEPT_OUTPUT = 64 * 1024;
  private static final Duration LAST_OUTPUT_WAIT = Duration.ofSeconds(5);

  private static final boolean WINDOWS = File.separatorChar == '\\';
  /** Un guillemet et les barres obliques inversées qui le précèdent. */
  private static final Pattern QUOTE = Pattern.compile("(\\\\*)\"");
  private static final Pattern FINAL_BACKSLASHES = Pattern.compile("(\\\\+)$");

  private final List<String> executable;

  public ProcessDockerCli(List<String> executable) {
    this.executable = List.copyOf(executable);
  }

  @Override
  public StepResult run(List<String> arguments, Map<String, String> environment, Duration timeout) {
    List<String> command = new ArrayList<>(executable);
    arguments.forEach(argument -> command.add(WINDOWS ? quoteForWindows(argument) : argument));
    try {
      ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
      builder.environment().putAll(environment);
      return await(builder.start(), timeout);
    } catch (IOException e) {
      throw new SandboxException("La commande docker ne peut pas être lancée : Docker est-il installé ?", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new SandboxException("Commande docker interrompue.", e);
    }
  }

  /**
   * Sous Windows, Java ne protège pas les guillemets contenus dans un argument : le programme lancé les
   * perdrait. Un argument déjà entouré de guillemets est, lui, transmis sans changement.
   */
  static String quoteForWindows(String argument) {
    if (argument.indexOf('"') < 0) {
      return argument;
    }
    String escaped = QUOTE.matcher(argument).replaceAll("$1$1\\\\\"");
    return '"' + FINAL_BACKSLASHES.matcher(escaped).replaceAll("$1$1") + '"';
  }

  private static StepResult await(Process process, Duration timeout) throws IOException, InterruptedException {
    process.getOutputStream().close();
    OutputTail tail = new OutputTail(KEPT_OUTPUT);
    Thread reader = Thread.ofVirtual().start(() -> drain(process.getInputStream(), tail));
    try {
      boolean finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
      if (!finished) {
        process.destroyForcibly().waitFor();
      }
      reader.join(LAST_OUTPUT_WAIT);
      return new StepResult(process.exitValue(), !finished, tail.text());
    } finally {
      process.destroyForcibly();
    }
  }

  /** Une lecture coupée par l'arrêt du processus n'est pas une erreur : ce qui a été lu est gardé. */
  private static void drain(InputStream output, OutputTail tail) {
    byte[] buffer = new byte[8192];
    try (output) {
      for (int read = output.read(buffer); read >= 0; read = output.read(buffer)) {
        tail.append(buffer, read);
      }
    } catch (IOException e) {
      // La fin de la sortie est perdue avec le processus arrêté.
    }
  }
}
