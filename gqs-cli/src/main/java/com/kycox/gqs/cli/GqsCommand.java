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

import com.kycox.gqs.adapters.account.PostgresAccountRegistry;
import com.kycox.gqs.adapters.account.PostgresAttemptStore;
import com.kycox.gqs.adapters.database.DatabaseSettings;
import com.kycox.gqs.adapters.detection.MavenProjectDetector;
import com.kycox.gqs.adapters.docker.DockerLeftovers;
import com.kycox.gqs.adapters.git.CloneLimits;
import com.kycox.gqs.adapters.git.JGitSourceRepository;
import com.kycox.gqs.adapters.gitleaks.GitleaksSecretScanner;
import com.kycox.gqs.adapters.gitleaks.GitleaksSettings;
import com.kycox.gqs.adapters.home.GqsHome;
import com.kycox.gqs.adapters.maven.MavenBuildRecipe;
import com.kycox.gqs.adapters.password.Argon2PasswordHasher;
import com.kycox.gqs.adapters.queue.PostgresProjectQueue;
import com.kycox.gqs.adapters.sandbox.DockerSandbox;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.adapters.sonar.SonarCodeAnalyser;
import com.kycox.gqs.adapters.sonar.SonarSettings;
import com.kycox.gqs.adapters.sonar.SonarToken;
import com.kycox.gqs.adapters.spotbugs.SpotBugsCodeScanner;
import com.kycox.gqs.adapters.spotbugs.SpotBugsSettings;
import com.kycox.gqs.adapters.trivy.TrivyLibraryScanner;
import com.kycox.gqs.adapters.trivy.TrivySettings;
import com.kycox.gqs.adapters.verdict.VerdictJson;
import com.kycox.gqs.core.AnalyseRepository;
import com.kycox.gqs.core.BuildProject;
import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.CreateAccount;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.Username;
import com.kycox.gqs.core.analysis.JudgeRepository;
import com.kycox.gqs.core.analysis.ProcessQueue;
import com.kycox.gqs.core.analysis.SecurityScanners;
import com.kycox.gqs.core.analysis.WatchPauses;
import com.kycox.gqs.core.analysis.WatchQueue;
import com.kycox.gqs.core.login.LoginThrottle;
import com.kycox.gqs.core.login.ResetAccount;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.nio.charset.Charset;
import java.time.Clock;
import java.util.concurrent.atomic.AtomicReference;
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

  /** Une image par Java, étiquetée de son numéro : {@code gqs-maven:21}. Construites à partir de {@code infra/sandbox}. */
  static final String BUILD_IMAGE = "gqs-maven";

  /** Héritée par les sous-commandes. */
  @Option(names = {"-h", "--help"}, usageHelp = true, scope = ScopeType.INHERIT, description = "Affiche cette aide.")
  private boolean helpRequested;

  private GqsCommand() {
  }

  public static void main(String[] args) {
    System.exit(assembled()
        .setOut(consoleWriter(System.out, System.getProperty("stdout.encoding")))
        .setErr(consoleWriter(System.err, System.getProperty("stderr.encoding")))
        .execute(args));
  }

  /**
   * picocli écrit en UTF-8 depuis Java 19, que le terminal ne lit pas forcément : les accents seraient illisibles.
   */
  static PrintWriter consoleWriter(OutputStream console, String encoding) {
    return new PrintWriter(console, true, Charset.forName(encoding));
  }

  /** La commande avec ses vrais adaptateurs. */
  static CommandLine assembled() {
    LocalWorkingDirectories directories = LocalWorkingDirectories.inGqsHome();
    DockerLeftovers dockerLeftovers = DockerLeftovers.create(System.err::println);
    PostgresProjectQueue queue = new PostgresProjectQueue(DatabaseSettings.local());
    return commandLine(new Adapters(
        new JGitSourceRepository(CloneLimits.DEFAULTS),
        new MavenProjectDetector(),
        new DockerSandbox(BUILD_IMAGE, ResourceLimits.DEFAULTS, System.err::println),
        new MavenBuildRecipe(),
        sonar(),
        new SecurityScanners(
            GitleaksSecretScanner.create(GitleaksSettings.defaults(), ResourceLimits.DEFAULTS, System.err::println),
            TrivyLibraryScanner.create(TrivySettings.defaults(), ResourceLimits.DEFAULTS, System.err::println),
            SpotBugsCodeScanner.create(SpotBugsSettings.defaults(), ResourceLimits.DEFAULTS, System.err::println)),
        directories,
        Interruption::watch,
        queue,
        queue,
        new AnalysisLock(GqsHome.directory().resolve("analyse.lock")),
        new LeftoversCleanup(dockerLeftovers::remove, () -> directories.deleteLeftovers(System.err::println)),
        WatchPauses.DEFAULTS,
        accounts()));
  }

  private static Accounts accounts() {
    PostgresAccountRegistry registry = new PostgresAccountRegistry(DatabaseSettings.local());
    LoginThrottle throttle = new LoginThrottle(new PostgresAttemptStore(DatabaseSettings.local()), Clock.systemUTC());
    Argon2PasswordHasher argon2 = new Argon2PasswordHasher();
    return new Accounts(new CreateAccount(argon2, registry), PasswordPrompt.onTerminal(), throttle,
        new ResetAccount(argon2, registry, throttle));
  }

  /** Le jeton Sonar vient de l'environnement de GQS ; il n'est donné qu'à l'adaptateur Sonar. */
  private static CodeAnalyser sonar() {
    return SonarToken.fromEnvironment(System.getenv())
        .<CodeAnalyser>map(token -> SonarCodeAnalyser.create(SonarSettings.defaults(), token,
            ResourceLimits.DEFAULTS, System.err::println))
        .orElseGet(MissingTokenAnalyser::new);
  }

  static CommandLine commandLine(Adapters adapters) {
    // Les traces s'écrivent sur la sortie d'erreur de la commande, qui n'existe qu'une fois celle-ci assemblée.
    AtomicReference<CommandLine> line = new AtomicReference<>();
    StepNotes notes = new StepNotes(adapters.steps(), () -> line.get().getErr());
    Progress progress = new Progress(() -> line.get().getErr(), Progress.HEARTBEAT, notes);
    BuildProject buildProject = new BuildProject(
        new ProgressSandbox(new InterruptibleSandbox(adapters.sandbox()), progress), adapters.recipe());
    CodeAnalyser analyser = new ProgressAnalyser(new InterruptibleAnalyser(adapters.analyser()), progress);
    JudgeRepository judgeRepository = new JudgeRepository(
        new AnalyseRepository(adapters.source(), adapters.detector()), buildProject, analyser,
        InterruptibleScanners.of(adapters.scanners()), new VerdictJson()::render, adapters.interruptions(), progress);
    ConsoleAnalysis analysis = new ConsoleAnalysis(judgeRepository, adapters.directories());
    ProcessQueue processQueue =
        new ProcessQueue(analyser, adapters.queue(), adapters.interruptions(), adapters.leftovers());
    ConsoleQueuePass pass = new ConsoleQueuePass(processQueue, analysis, notes);
    WatchQueue watchQueue = new WatchQueue(analyser, adapters.queue(), adapters.lock(), adapters.interruptions(),
        ExpectedFailures::include, adapters.pauses());
    ConsoleQueueWatch watch = new ConsoleQueueWatch(watchQueue, pass::run);
    line.set(new CommandLine(new GqsCommand())
        .addSubcommand(new AnalyseCommand(analysis, analyser, adapters.lock(), adapters.leftovers()))
        .addSubcommand(new AddCommand(adapters.queue()))
        .addSubcommand(new ProcessCommand(pass, watch, adapters.lock()))
        .addSubcommand(new CreateAdminCommand(adapters.accounts()))
        .addSubcommand(new ResetLoginAttemptsCommand(adapters.accounts()))
        .addSubcommand(new ResetAccountCommand(adapters.accounts()))
        .registerConverter(RepositoryUrl.class, reportingRefusals(RepositoryUrl::parse))
        .registerConverter(GitRef.class, reportingRefusals(GitRef::new))
        .registerConverter(Username.class, reportingRefusals(Username::new))
        .setExecutionExceptionHandler(reportingExpectedFailures()));
    return line.get();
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

  /** Un échec prévu s'annonce simplement ; toute autre erreur garde sa pile d'appels. */
  private static IExecutionExceptionHandler reportingExpectedFailures() {
    return (error, command, arguments) -> {
      if (!ExpectedFailures.include(error)) {
        throw error;
      }
      ExpectedFailures.print(error, command.getErr());
      return command.getCommandSpec().exitCodeOnExecutionException();
    };
  }
}
