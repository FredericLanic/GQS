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
package com.kycox.gqs.cli;

import com.kycox.gqs.adapters.git.JGitSourceRepository;
import com.kycox.gqs.core.AnalyseRepository;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.RepositoryFetchException;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.SourceRepository;
import java.time.Duration;
import java.util.function.Function;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.IExecutionExceptionHandler;
import picocli.CommandLine.ITypeConverter;
import picocli.CommandLine.Option;
import picocli.CommandLine.ScopeType;
import picocli.CommandLine.TypeConversionException;

/**
 * La commande {@code gqs} : le seul endroit qui assemble le cœur et ses adaptateurs.
 * Codes de sortie : 0 réussite, 1 échec, 2 commande mal écrite.
 */
@Command(name = "gqs",
    description = "Juge la qualité et la sécurité d'un dépôt GitHub.")
public final class GqsCommand {

  private static final Duration MAXIMUM_CLONE_DURATION = Duration.ofMinutes(10);

  /** Héritée par les sous-commandes. */
  @Option(names = {"-h", "--help"}, usageHelp = true, scope = ScopeType.INHERIT, description = "Affiche cette aide.")
  private boolean helpRequested;

  private GqsCommand() {
  }

  public static void main(String[] args) {
    SourceRepository source = new JGitSourceRepository(MAXIMUM_CLONE_DURATION);
    System.exit(commandLine(source, new LocalWorkingDirectories(LocalWorkingDirectories.defaultParent())).execute(args));
  }

  static CommandLine commandLine(SourceRepository source, WorkingDirectories directories) {
    AnalyseCommand analyse = new AnalyseCommand(new AnalyseRepository(source), directories);
    return new CommandLine(new GqsCommand())
        .addSubcommand(analyse)
        .registerConverter(RepositoryUrl.class, reportingRefusals(RepositoryUrl::parse))
        .registerConverter(GitRef.class, reportingRefusals(GitRef::new))
        .setExecutionExceptionHandler(reportingFetchFailures());
  }

  /** Une valeur refusée par le cœur est une commande mal écrite : picocli affiche alors le message et l'aide. */
  private static <T> ITypeConverter<T> reportingRefusals(Function<String, T> parse) {
    return text -> {
      try {
        return parse.apply(text);
      } catch (IllegalArgumentException refusal) {
        throw new TypeConversionException(refusal.getMessage());
      }
    };
  }

  /** Un dépôt impossible à récupérer s'annonce en une ligne ; toute autre erreur garde sa pile d'appels. */
  private static IExecutionExceptionHandler reportingFetchFailures() {
    return (error, command, arguments) -> {
      if (!(error instanceof RepositoryFetchException)) {
        throw error;
      }
      command.getErr().println(error.getMessage());
      return command.getCommandSpec().exitCodeOnExecutionException();
    };
  }
}
