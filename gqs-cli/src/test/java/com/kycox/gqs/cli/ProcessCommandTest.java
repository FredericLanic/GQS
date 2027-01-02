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

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.adapters.queue.PostgresProjectQueue;
import com.kycox.gqs.adapters.queue.TestDatabase;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.AnalysisRequest;
import com.kycox.gqs.core.AnalysisStep;
import com.kycox.gqs.core.BuildOutputs;
import com.kycox.gqs.core.BuildResult;
import com.kycox.gqs.core.BuildStatus;
import com.kycox.gqs.core.BuildStep;
import com.kycox.gqs.core.ClonedRepository;
import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.CodeFindings;
import com.kycox.gqs.core.CodeSecurityScanner;
import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.CoverageCounts;
import com.kycox.gqs.core.DetectionSource;
import com.kycox.gqs.core.GateStatus;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.JavaRuntime;
import com.kycox.gqs.core.LibraryFindings;
import com.kycox.gqs.core.LibraryScanner;
import com.kycox.gqs.core.ProjectDescription;
import com.kycox.gqs.core.QualityMeasures;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.Rating;
import com.kycox.gqs.core.RepositoryAnalysisException;
import com.kycox.gqs.core.RepositoryExtractionException;
import com.kycox.gqs.core.RepositoryFetchException;
import com.kycox.gqs.core.RepositoryNotFoundException;
import com.kycox.gqs.core.RepositoryTooLargeException;
import com.kycox.gqs.core.RepositoryUrl;
import com.kycox.gqs.core.RequestState;
import com.kycox.gqs.core.Requester;
import com.kycox.gqs.core.SandboxException;
import com.kycox.gqs.core.SandboxSession;
import com.kycox.gqs.core.SecretFindings;
import com.kycox.gqs.core.SecretScanner;
import com.kycox.gqs.core.StepProgress;
import com.kycox.gqs.core.StepResult;
import com.kycox.gqs.core.UnknownRefException;
import com.kycox.gqs.core.UnsupportedProjectException;
import com.kycox.gqs.core.analysis.SecurityScanners;
import com.kycox.gqs.core.analysis.WatchPauses;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

class ProcessCommandTest {

  private static final Requester HERE = new Requester.ThisComputer();

  private static final CommitSha COMMIT = new CommitSha("b9f40e4b637c21843db7714c10d32a7980e495c2");
  private static final RepositoryUrl FIRST = new RepositoryUrl("owner", "first");
  private static final RepositoryUrl SECOND = new RepositoryUrl("owner", "second");

  @TempDir
  private Path folder;

  private final StringWriter out = new StringWriter();
  private final StringWriter err = new StringWriter();
  private final List<Interruption> interruptions = new ArrayList<>();
  private final List<RepositoryUrl> cloned = new ArrayList<>();

  /** Ce qui se passe quand un dépôt donné arrive au clone, au build, dans Sonar ou à la recherche de secrets. */
  private final Map<RepositoryUrl, Runnable> atClone = new HashMap<>();
  private final Map<RepositoryUrl, BuildStatus> builds = new HashMap<>();
  private final Map<RepositoryUrl, Runnable> atAnalysis = new HashMap<>();
  private Runnable atSecretScan = () -> { };
  private Runnable atLibraryScan = () -> { };
  private Runnable atBuild = () -> { };
  private GateStatus gate = GateStatus.PASSED;
  private boolean sonarDown;
  private Runnable atSonarCheck = () -> { };
  /** Les dépôts déjà clonés au moment de chaque ménage. */
  private final List<List<RepositoryUrl>> clonedBeforeCleanup = new ArrayList<>();

  private TestDatabase database;
  private PostgresProjectQueue queue;

  @BeforeEach
  void fillTheQueue() {
    database = TestDatabase.emptied();
    queue = new PostgresProjectQueue(database.settings(folder));
    queue.add(FIRST, GitRef.DEFAULT_BRANCH, HERE);
    queue.add(SECOND, new GitRef("main"), HERE);
  }

  @Test
  void judgesEveryRepositoryThenStops() throws SQLException {
    int exitCode = run("process");

    assertThat(exitCode).isZero();
    assertThat(cloned).containsExactly(FIRST, SECOND);
    assertThat(statuses()).containsExactly("DONE PUBLISHABLE", "DONE PUBLISHABLE");
    assertThat(out.toString()).contains("=== n° 1 : owner/first (branche par défaut)", "Demandes traitées : 2",
        "  n° 2 : owner/second (main) : publiable");
  }

  @Test
  void saysThatTheQueueIsEmptyWithoutNeedingSonar() {
    run("process");
    sonarDown = true;

    int exitCode = run("process");

    assertThat(exitCode).isZero();
    assertThat(out.toString()).contains("La file d'attente est vide.");
  }

  @Test
  void removesTheClonesOfAKilledProgramButNotTheOnesToKeep() throws IOException {
    Path abandoned = Files.createDirectories(folder.resolve("temporary/gqs-1/.git"));
    Path kept = Files.createDirectories(folder.resolve("work/gqs-2/.git"));

    assertThat(run("process")).isZero();

    assertThat(abandoned.getParent()).doesNotExist();
    assertThat(kept).isDirectory();
    assertThat(clonedBeforeCleanup).as("un seul ménage, avant le premier clone").containsExactly(List.of());
    assertThat(cloned).containsExactly(FIRST, SECOND);
    assertThat(err.toString()).contains("Clones d'une analyse précédente supprimés : 1.");
  }

  @Test
  void goesOnAfterAnUncertainVerdict() throws SQLException {
    atSecretScan = () -> {
      atSecretScan = () -> { };
      throw new AnalysisException("Gitleaks a échoué.");
    };

    int exitCode = run("process");

    assertThat(exitCode).isZero();
    assertThat(statuses()).containsExactly("DONE UNCERTAIN", "DONE PUBLISHABLE");
  }

  @Test
  void succeedsEvenWhenARepositoryIsRejected() throws SQLException {
    atAnalysis.put(FIRST, () -> gate = GateStatus.FAILED);
    atAnalysis.put(SECOND, () -> gate = GateStatus.PASSED);

    assertThat(run("process")).isZero();
    assertThat(statuses()).containsExactly("DONE REJECTED", "DONE PUBLISHABLE");
  }

  @Test
  void recordsNoUncertainVerdictWhenDockerAndSonarWentDown() throws SQLException {
    atSecretScan = () -> {
      sonarDown = true;
      throw new AnalysisException("Gitleaks a échoué (code 1).");
    };

    assertThat(run("process")).isEqualTo(1);
    assertThat(statuses()).containsExactly("WAITING", "WAITING");
  }

  @Test
  void recordsNoFailedBuildWhenDockerAndSonarWentDown() throws SQLException {
    builds.put(FIRST, BuildStatus.BUILD_FAILED);
    atBuild = () -> sonarDown = true;

    assertThat(run("process")).isEqualTo(1);
    assertThat(statuses()).containsExactly("WAITING", "WAITING");
  }

  @Test
  void recordsNoFailedBuildWhenInterrupted() throws SQLException {
    builds.put(FIRST, BuildStatus.BUILD_FAILED);
    atBuild = this::interrupt;

    assertThat(run("process")).isEqualTo(1);
    assertThat(cloned).containsExactly(FIRST);
    assertThat(statuses()).containsExactly("WAITING", "WAITING");
  }

  @Test
  void stopsWhenTheScannerCannotStartEvenThoughSonarAnswers() throws SQLException {
    atAnalysis.put(FIRST, () -> {
      throw new AnalysisException("Le scanner Sonar a échoué (code 125) : network gqs-sonar_scan not found");
    });

    assertThat(run("process")).isEqualTo(1);
    assertThat(cloned).containsExactly(FIRST);
    assertThat(statuses()).containsExactly("WAITING", "WAITING");
  }

  @Test
  void marksAFailedBuildAndGoesOn() throws SQLException {
    builds.put(FIRST, BuildStatus.BUILD_FAILED);

    int exitCode = run("process");

    assertThat(exitCode).isZero();
    assertThat(statuses()).containsExactly(
        "FAILED échec du build ou des tests (commit " + COMMIT.value() + ")", "DONE PUBLISHABLE");
  }

  @Test
  void marksARepositoryThatDoesNotExistAndGoesOn() throws SQLException {
    atClone.put(FIRST, () -> {
      throw new RepositoryNotFoundException(FIRST, null);
    });

    assertThat(run("process")).isZero();
    assertThat(statuses()).containsExactly("FAILED Dépôt introuvable ou privé : owner/first", "DONE PUBLISHABLE");
    assertThat(err.toString()).contains("Dépôt introuvable ou privé : owner/first");
  }

  @Test
  void marksARepositoryThatIsTooLargeAndGoesOn() throws SQLException {
    atClone.put(FIRST, () -> {
      throw new RepositoryTooLargeException(FIRST, "plus de 1024 Mo de fichiers", null);
    });

    assertThat(run("process")).isZero();
    assertThat(statuses()).containsExactly(
        "FAILED Dépôt trop gros : owner/first (plus de 1024 Mo de fichiers)", "DONE PUBLISHABLE");
  }

  @Test
  void marksARepositoryThatCannotBeWrittenOnThisComputerAndGoesOn() throws SQLException {
    atClone.put(FIRST, () -> {
      throw new RepositoryExtractionException(FIRST, null);
    });

    assertThat(run("process")).isZero();
    assertThat(statuses()).first().asString().startsWith("FAILED Dépôt impossible à extraire");
    assertThat(statuses()).last().isEqualTo("DONE PUBLISHABLE");
  }

  @Test
  void marksAMissingReferenceAndAnUnsupportedProject() throws SQLException {
    atClone.put(FIRST, () -> {
      throw new UnsupportedProjectException("Pas de pom.xml");
    });
    atClone.put(SECOND, () -> {
      throw new UnknownRefException(SECOND, new GitRef("main"));
    });

    assertThat(run("process")).isZero();
    assertThat(statuses()).allMatch(status -> status.startsWith("FAILED"));
  }

  @Test
  void stopsWhenTheNetworkFailsAndTriesTheOthersFirstNextTime() throws SQLException {
    atClone.put(FIRST, () -> {
      throw new RepositoryFetchException("Clone impossible", null);
    });

    assertThat(run("process")).isEqualTo(1);
    assertThat(statuses()).containsExactly("WAITING", "WAITING");

    assertThat(run("process")).isEqualTo(1);
    assertThat(cloned).containsExactly(FIRST, SECOND, FIRST);
    assertThat(statuses()).containsExactly("WAITING", "DONE PUBLISHABLE");
    assertThat(out.toString()).contains("Demandes traitées : 1");
  }

  @Test
  void stopsWhenDockerFails() throws SQLException {
    atAnalysis.put(FIRST, () -> {
      throw new SandboxException("Docker est-il installé ?", null);
    });

    assertThat(run("process")).isEqualTo(1);
    assertThat(statuses()).containsExactly("WAITING", "WAITING");
  }

  @Test
  void givesTheRequestBackAfterAnOutage() {
    atAnalysis.put(FIRST, () -> {
      assertThat(firstRequest()).isInstanceOf(RequestState.Running.class);
      throw new SandboxException("Docker est-il installé ?", null);
    });

    assertThat(run("process")).isEqualTo(1);
    assertThat(firstRequest()).isEqualTo(new RequestState.Waiting());
  }

  @Test
  void givesTheRequestBackWhenInterrupted() {
    atBuild = this::interrupt;

    assertThat(run("process")).isEqualTo(1);
    assertThat(firstRequest()).isEqualTo(new RequestState.Waiting());
  }

  @Test
  void notesTheStepsOfTheRequestInProgress() {
    List<StepProgress> during = new ArrayList<>();
    atSecretScan = () -> {
      if (cloned.size() == 1) {
        during.addAll(queue.findSteps(1, HERE));
      }
    };

    assertThat(run("process")).isZero();

    assertThat(during).extracting(StepProgress::step)
        .containsExactly(AnalysisStep.CLONE, AnalysisStep.SONAR, AnalysisStep.SECRETS);
    assertThat(during).extracting(step -> step.finishedAt().isPresent()).containsExactly(true, true, false);
    assertThat(queue.findSteps(1, HERE)).hasSizeGreaterThan(during.size())
        .allMatch(step -> step.finishedAt().isPresent());
  }

  @Test
  void notesTheNextStepAfterASearchThatFails() {
    atSecretScan = () -> {
      throw new AnalysisException("Gitleaks a échoué.");
    };
    List<StepProgress> during = new ArrayList<>();
    atLibraryScan = () -> {
      if (cloned.size() == 1) {
        during.addAll(queue.findSteps(1, HERE));
      }
    };

    assertThat(run("process")).isZero();

    assertThat(during).filteredOn(step -> step.finishedAt().isEmpty())
        .extracting(StepProgress::step).containsExactly(AnalysisStep.LIBRARIES);
  }

  @Test
  void stillReportsTheOutageWhenTheRequestCannotBeGivenBack() {
    atAnalysis.put(FIRST, () -> {
      makeTheQueueUnreachable();
      throw new SandboxException("Docker est-il installé ?", null);
    });

    assertThat(run("process")).isEqualTo(1);
    assertThat(err.toString()).contains("La demande n° 1 n'a pas pu être rendue à la file.",
        "Docker est-il installé ?");
  }

  @Test
  void stopsWhenSonarGoesDownDuringAnAnalysis() throws SQLException {
    atAnalysis.put(FIRST, () -> {
      sonarDown = true;
      throw new RepositoryAnalysisException("Le scanner Sonar a échoué (code 1) : Sonar est injoignable");
    });

    assertThat(run("process")).isEqualTo(1);
    assertThat(cloned).containsExactly(FIRST);
    assertThat(statuses()).containsExactly("WAITING", "WAITING");
  }

  @Test
  void blamesTheRepositoryWhenItsAnalysisFailsWhileSonarIsHealthy() throws SQLException {
    atAnalysis.put(FIRST, () -> {
      throw new RepositoryAnalysisException("Le scanner Sonar a échoué (code 1) :\ndétail");
    });

    assertThat(run("process")).isZero();
    assertThat(statuses()).containsExactly("FAILED Le scanner Sonar a échoué (code 1) :\ndétail", "DONE PUBLISHABLE");
  }

  @Test
  void summarizesAFailureByTheFirstLineOfItsReason() {
    atAnalysis.put(FIRST, () -> {
      throw new RepositoryAnalysisException("Le scanner Sonar a échoué (code 1) :\ndétail");
    });

    assertThat(run("process")).isZero();
    assertThat(out.toString().lines())
        .contains("  n° 1 : owner/first (branche par défaut) : échec, Le scanner Sonar a échoué (code 1) :")
        .doesNotContain("détail");
  }

  @Test
  void takesNothingWhenSonarIsAlreadyDown() throws SQLException {
    sonarDown = true;

    assertThat(run("process")).isEqualTo(1);
    assertThat(cloned).isEmpty();
    assertThat(statuses()).containsExactly("WAITING", "WAITING");
  }

  @Test
  void recordsNoVerdictWhenInterruptedDuringASecurityScan() throws SQLException {
    atSecretScan = () -> {
      interrupt();
      throw new AnalysisException("Gitleaks a échoué (code 137).");
    };

    assertThat(run("process")).isEqualTo(1);
    assertThat(cloned).containsExactly(FIRST);
    assertThat(statuses()).containsExactly("WAITING", "WAITING");
  }

  @Test
  void recordsNoFailureWhenInterruptedDuringTheClone() throws SQLException {
    atClone.put(FIRST, () -> {
      interrupt();
      throw new UnsupportedProjectException("Pas de pom.xml");
    });

    assertThat(run("process")).isEqualTo(1);
    assertThat(statuses()).containsExactly("WAITING", "WAITING");
  }

  @Test
  void watchesOnAfterAnOutageAndStopsWhenInterruptedDuringAClone() throws SQLException {
    atClone.put(FIRST, () -> {
      if (cloned.size() > 1) {
        interrupt();
      }
      throw new RepositoryFetchException("Clone impossible", null);
    });

    assertThat(run("process", "--watch")).isEqualTo(1);

    assertThat(cloned).containsExactly(FIRST, SECOND, FIRST);
    assertThat(statuses()).containsExactly("WAITING", "DONE PUBLISHABLE");
    assertThat(firstRequest()).isEqualTo(new RequestState.Waiting());
    assertThat(clonedBeforeCleanup).as("un ménage au début de chaque passage").hasSize(2);
    assertThat(out.toString()).contains("Résultat enregistré : n° 2 : owner/second (main) : publiable")
        .doesNotContain("Demandes traitées");
    assertThat(err.toString()).containsOnlyOnce("Panne : nouvel essai");
  }

  @Test
  void takesNothingMoreWhenInterruptedBetweenTwoRequests() throws SQLException {
    atSonarCheck = () -> {
      if (cloned.size() == 1) {
        interrupt();
      }
    };

    assertThat(run("process", "--watch")).isEqualTo(1);

    assertThat(cloned).containsExactly(FIRST);
    assertThat(statuses()).containsExactly("DONE PUBLISHABLE", "WAITING");
    assertThat(attempts()).containsExactly("1", "0");
  }

  @Test
  void doesNotStartWatchingWithoutSonar() {
    sonarDown = true;

    assertThat(run("process", "--watch")).isEqualTo(1);
    assertThat(cloned).isEmpty();
    assertThat(err.toString()).contains("Sonar est injoignable").doesNotContain("Panne");
  }

  @Test
  void doesNothingWhileAnotherAnalysisRuns() throws Exception {
    Path verdict = Files.writeString(folder.resolve("verdict.json"), "le verdict de l'autre analyse");

    new AnalysisLock(folder.resolve("analyse.lock")).whileHeld(new PrintWriter(err), () -> {
      assertThat(run("process")).isEqualTo(1);
      assertThat(run("analyse", "https://github.com/owner/first", "--json", verdict.toString())).isEqualTo(1);
      return 0;
    });

    assertThat(cloned).isEmpty();
    assertThat(clonedBeforeCleanup).as("aucun ménage pendant l'autre analyse").isEmpty();
    assertThat(verdict).exists();
    assertThat(err.toString().lines()).containsExactly(AnalysisLock.BUSY, AnalysisLock.BUSY);
  }

  private RequestState firstRequest() {
    return queue.find(1, HERE).orElseThrow().state();
  }

  /** La base ne peut plus être jointe. */
  private void makeTheQueueUnreachable() {
    try {
      // Sans son mot de passe, la base ne répond plus à ce programme.
      Files.delete(folder.resolve("database.password"));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private void interrupt() {
    interruptions.forEach(interruption -> interruption.hook().run());
  }

  private List<String> statuses() throws SQLException {
    return requests("status || coalesce(' ' || verdict, ' ' || failure, '')");
  }

  private List<String> attempts() throws SQLException {
    return requests("attempts");
  }

  /** Une valeur SQL par demande, dans l'ordre des numéros. */
  private List<String> requests(String value) throws SQLException {
    try (Connection connection = database.connect();
        Statement query = connection.createStatement();
        ResultSet row = query.executeQuery("SELECT " + value + " FROM queued_project ORDER BY id")) {
      List<String> values = new ArrayList<>();
      while (row.next()) {
        values.add(row.getString(1));
      }
      return values;
    }
  }

  private int run(String... arguments) {
    LocalWorkingDirectories directories =
        new LocalWorkingDirectories(folder.resolve("work"), folder.resolve("temporary"));
    Adapters adapters = new Adapters(
        (url, ref, directory) -> {
          cloned.add(url);
          atClone.getOrDefault(url, () -> { }).run();
          return new ClonedRepository(url, COMMIT, directory);
        },
        sources -> new ProjectDescription(JavaRuntime.JAVA_21, DetectionSource.POM, List.of()),
        (sources, java) -> new IdleSession(),
        (session, project) -> {
          atBuild.run();
          return new BuildResult(builds.getOrDefault(cloned.getLast(), BuildStatus.SUCCEEDED), "");
        },
        new FakeSonar(), new SecurityScanners(new FakeGitleaks(), new FakeTrivy(), new FakeSpotBugs()),
        directories,
        notice -> {
          Interruption interruption = Interruption.watch(notice);
          interruptions.add(interruption);
          return interruption;
        },
        queue, queue, new AnalysisLock(folder.resolve("analyse.lock")), () -> {
          clonedBeforeCleanup.add(List.copyOf(cloned));
          directories.deleteLeftovers(message -> err.append(message).append('\n'));
        }, new WatchPauses(Duration.ofMillis(1), Duration.ofMillis(1), Duration.ofMillis(1)), null);
    CommandLine command = GqsCommand.commandLine(adapters)
        .setOut(new PrintWriter(out, true)).setErr(new PrintWriter(err, true));
    return command.execute(arguments);
  }

  private static final class IdleSession implements SandboxSession {

    @Override
    public StepResult run(BuildStep step) {
      return new StepResult(0, false, "");
    }

    @Override
    public BuildOutputs outputs() {
      return new BuildOutputs() {
      };
    }

    @Override
    public void close() {
      // Rien à détruire.
    }
  }

  private final class FakeSonar implements CodeAnalyser {

    @Override
    public void checkReady() {
      atSonarCheck.run();
      if (sonarDown) {
        throw new AnalysisException("Sonar est injoignable");
      }
    }

    @Override
    public QualityReport analyse(AnalysisRequest request) {
      atAnalysis.getOrDefault(request.repository(), () -> { }).run();
      return new QualityReport(gate, List.of(),
          new QualityMeasures(Optional.of(97.3), 0.5, 100, 0, 0, 0, Rating.A, Rating.A, Rating.A,
              Map.of("java", 100), Map.of("java", new CoverageCounts(100, 3))), "http://localhost:9000/d");
    }

    @Override
    public void cancel() {
      // Rien à arrêter.
    }
  }

  private final class FakeGitleaks implements SecretScanner {

    @Override
    public SecretFindings scan(Path sources) {
      atSecretScan.run();
      return SecretFindings.none(12);
    }

    @Override
    public void cancel() {
      // Rien à arrêter.
    }
  }

  private final class FakeTrivy implements LibraryScanner {

    @Override
    public LibraryFindings scan(Path sources) {
      atLibraryScan.run();
      return LibraryFindings.none(12);
    }

    @Override
    public void cancel() {
      // Rien à arrêter.
    }
  }

  private static final class FakeSpotBugs implements CodeSecurityScanner {

    @Override
    public CodeFindings scan(BuildOutputs outputs) {
      return CodeFindings.none(30);
    }

    @Override
    public void cancel() {
      // Rien à arrêter.
    }
  }
}
