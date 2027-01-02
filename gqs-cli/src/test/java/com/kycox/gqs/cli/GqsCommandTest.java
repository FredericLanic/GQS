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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.adapters.queue.PostgresProjectQueue;
import com.kycox.gqs.adapters.queue.TestDatabase;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.AnalysisRequest;
import com.kycox.gqs.core.AnalysisStep;
import com.kycox.gqs.core.BuildOutputs;
import com.kycox.gqs.core.BuildRecipe;
import com.kycox.gqs.core.BuildResult;
import com.kycox.gqs.core.BuildStatus;
import com.kycox.gqs.core.ClonedRepository;
import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.CoverageCounts;
import com.kycox.gqs.core.DetectionSource;
import com.kycox.gqs.core.InvalidProjectConfigurationException;
import com.kycox.gqs.core.JavaRuntime;
import com.kycox.gqs.core.GateCondition;
import com.kycox.gqs.core.GateStatus;
import com.kycox.gqs.core.GitRef;
import com.kycox.gqs.core.NetworkAccess;
import com.kycox.gqs.core.ProjectDescription;
import com.kycox.gqs.core.ProjectDetector;
import com.kycox.gqs.core.QualityMeasures;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.Rating;
import com.kycox.gqs.core.RepositoryNotFoundException;
import com.kycox.gqs.core.SandboxException;
import com.kycox.gqs.core.SandboxSession;
import com.kycox.gqs.core.SecretFinding;
import com.kycox.gqs.core.SecretFindings;
import com.kycox.gqs.core.LibraryFinding;
import com.kycox.gqs.core.LibraryFindings;
import com.kycox.gqs.core.LibraryScanner;
import com.kycox.gqs.core.CodeFinding;
import com.kycox.gqs.core.CodeFindings;
import com.kycox.gqs.core.CodeSecurityScanner;
import com.kycox.gqs.core.SecretScanner;
import com.kycox.gqs.core.StepJournal;
import com.kycox.gqs.core.StepResult;
import com.kycox.gqs.core.BuildStep;
import com.kycox.gqs.core.Sandbox;
import com.kycox.gqs.core.SourceRepository;
import com.kycox.gqs.core.UnknownRefException;
import com.kycox.gqs.core.UnsupportedProjectException;
import com.kycox.gqs.core.analysis.SecurityScanners;
import com.kycox.gqs.core.analysis.WatchPauses;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

class GqsCommandTest {

  private static final String URL = "https://github.com/owner/repo";
  private static final CommitSha COMMIT = new CommitSha("b9f40e4b637c21843db7714c10d32a7980e495c2");

  @TempDir
  private Path parent;

  private final StringWriter out = new StringWriter();
  private final StringWriter err = new StringWriter();

  /** Ce que la sortie d'erreur dit d'un échec ou d'un avertissement, sans les traces d'avancement. */
  private List<String> failures() {
    return err.toString().lines()
        .filter(line -> !line.startsWith("Clone :") && !line.startsWith("Étape ") && !line.startsWith("Sonar : analyse") && !line.startsWith("Gitleaks : recherche") && !line.startsWith("Trivy : recherche") && !line.startsWith("SpotBugs : recherche")
            && !line.startsWith("Sonar   : serveur et jeton") && !line.startsWith("  terminé") && !line.startsWith("  ..."))
        .toList();
  }
  private final List<GitRef> requestedRefs = new ArrayList<>();
  private final List<Path> usedDirectories = new ArrayList<>();

  private int destroyedSandboxes;
  /** Le nombre de dépôts déjà demandés au moment de chaque ménage. */
  private final List<Integer> requestedBeforeCleanup = new ArrayList<>();
  private Interruption interruption;
  private ProjectDetector detector =
      sources -> new ProjectDescription(JavaRuntime.JAVA_17, DetectionSource.POM, List.of());
  private JavaRuntime sandboxJava;
  private BuildRecipe recipe = (session, project) -> {
    session.run(new BuildStep(List.of("mvn"), NetworkAccess.NONE, Duration.ofMinutes(1)));
    return new BuildResult(BuildStatus.SUCCEEDED, "BUILD SUCCESS");
  };

  private final Sandbox sandbox = (sources, java) -> {
    sandboxJava = java;
    return new SandboxSession() {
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
        destroyedSandboxes++;
      }
    };
  };

  private final List<AnalysisRequest> analysed = new ArrayList<>();
  private int cancelled;
  private AnalysisException notReady;
  private Supplier<QualityReport> sonarReport = () -> report(GateStatus.PASSED, Optional.of(97.3), List.of());

  private final CodeAnalyser analyser = new CodeAnalyser() {
    @Override
    public void checkReady() {
      if (notReady != null) {
        throw notReady;
      }
    }

    @Override
    public QualityReport analyse(AnalysisRequest request) {
      analysed.add(request);
      return sonarReport.get();
    }

    @Override
    public void cancel() {
      cancelled++;
    }
  };

  private final List<Path> scannedForSecrets = new ArrayList<>();
  private int secretScansCancelled;
  private Supplier<SecretFindings> secretFindings = () -> SecretFindings.none(12);

  private final List<Path> scannedForLibraries = new ArrayList<>();
  private int libraryScansCancelled;
  private Supplier<LibraryFindings> libraryFindings = () -> LibraryFindings.none(12);

  private final LibraryScanner libraryScanner = new LibraryScanner() {
    @Override
    public LibraryFindings scan(Path sources) {
      scannedForLibraries.add(sources);
      return libraryFindings.get();
    }

    @Override
    public void cancel() {
      libraryScansCancelled++;
    }
  };

  private final List<BuildOutputs> scannedForCodeProblems = new ArrayList<>();
  private int codeScansCancelled;
  private Supplier<CodeFindings> codeFindings = () -> CodeFindings.none(30);

  private final CodeSecurityScanner codeScanner = new CodeSecurityScanner() {
    @Override
    public CodeFindings scan(BuildOutputs outputs) {
      scannedForCodeProblems.add(outputs);
      return codeFindings.get();
    }

    @Override
    public void cancel() {
      codeScansCancelled++;
    }
  };

  private final SecretScanner secretScanner = new SecretScanner() {
    @Override
    public SecretFindings scan(Path sources) {
      scannedForSecrets.add(sources);
      return secretFindings.get();
    }

    @Override
    public void cancel() {
      secretScansCancelled++;
    }
  };

  private static QualityReport report(GateStatus gate, Optional<Double> coverage, List<GateCondition> conditions) {
    return new QualityReport(gate, conditions,
        new QualityMeasures(coverage, 0.5, 17465, 2, 1, 3, Rating.A, Rating.D, Rating.B,
            Map.of("java", 17465), Map.of("java", new CoverageCounts(100, 3))), "http://localhost:9000/d");
  }

  private final SourceRepository found = (url, ref, directory) -> {
    requestedRefs.add(ref);
    usedDirectories.add(directory);
    return new ClonedRepository(url, COMMIT, directory);
  };

  @Test
  void announcesTheCommitThenRemovesTheClone() {
    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isZero();
    assertThat(out.toString()).contains("owner/repo", COMMIT.value()).doesNotContain("Dossier");
    assertThat(requestedRefs).containsExactly(GitRef.DEFAULT_BRANCH);
    assertThat(usedDirectories).singleElement().satisfies(directory -> assertThat(directory).doesNotExist());
  }

  @Test
  void tellsEachStageOnTheErrorOutputAndKeepsTheReportClean() {
    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isZero();
    assertThat(err.toString()).contains("Sonar   : serveur et jeton vérifiés", "Clone : téléchargement du dépôt",
        "Étape 1 du bac à sable", "Sonar : analyse dans un conteneur de confiance", "terminé en");
    assertThat(out.toString()).doesNotContain("Étape").doesNotContain("terminé en");
  }

  @Test
  void buildsTheCloneInASandboxThenDestroysIt() {
    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isZero();
    assertThat(out.toString()).contains("réussi, tests compris");
    assertThat(destroyedSandboxes).isEqualTo(1);
  }

  @Test
  void showsTheEndOfTheOutputOfAFailedBuild() {
    String output = "première ligne\n" + "suite\n".repeat(60) + "dernière ligne";
    recipe = (session, project) -> new BuildResult(BuildStatus.BUILD_FAILED, output);

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(err.toString()).contains("dernière ligne", "échec du build ou des tests")
        .doesNotContain("première ligne");
  }

  @Test
  void namesTheOtherFailures() {
    recipe = (session, project) -> new BuildResult(BuildStatus.DEPENDENCIES_FAILED, "");
    run(found, "analyse", URL);
    recipe = (session, project) -> new BuildResult(BuildStatus.TIMED_OUT, "");
    run(found, "analyse", URL);

    assertThat(err.toString()).contains("préparation impossible", "durée maximale dépassée");
  }

  @Test
  void saysHowToRepairASandboxThatCannotWork() {
    recipe = (session, project) -> {
      throw new SandboxException("Docker ne répond pas.", null);
    };

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(failures()).hasSize(2).first().isEqualTo("Docker ne répond pas.");
    assertThat(err.toString()).contains("--build-arg JDK=21 -t gqs-maven:21 infra/sandbox");
    assertThat(destroyedSandboxes).isEqualTo(1);
  }

  @Test
  void doesNotJudgeTheCodeWhenInterrupted() {
    recipe = (session, project) -> {
      interruption.hook().run();
      return new BuildResult(BuildStatus.BUILD_FAILED, "sortie coupée");
    };

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(failures()).containsExactly("Analyse interrompue : nettoyage en cours.");
  }

  @Test
  void staysQuietAboutTheSandboxDestroyedByAnInterruption() {
    recipe = (session, project) -> {
      interruption.hook().run();
      throw new SandboxException("Le bac à sable est déjà détruit.", null);
    };

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(failures()).containsExactly("Analyse interrompue : nettoyage en cours.");
  }

  @Test
  void announcesTheProjectAndBuildsItWithItsJava() {
    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isZero();
    assertThat(out.toString()).contains("Projet  : Maven, Java 17 (lu dans pom.xml)").doesNotContain("profils");
    assertThat(sandboxJava).isEqualTo(JavaRuntime.JAVA_17);
  }

  @Test
  void saysWhereTheJavaAndTheProfilesComeFrom() {
    detector = sources -> new ProjectDescription(JavaRuntime.JAVA_21, DetectionSource.GQS_YML, List.of("ci", "fast"));
    run(found, "analyse", URL);
    detector = sources -> new ProjectDescription(JavaRuntime.DEFAULT, DetectionSource.DEFAULT, List.of());
    run(found, "analyse", URL);

    assertThat(out.toString()).contains("Java 21 (demandé par gqs.yml), profils ci, fast",
        "Java 21 (choix par défaut : le dépôt ne l'indique pas)");
  }

  @Test
  void stopsBeforeTheBuildWhenTheProjectIsNotSupported() {
    detector = sources -> {
      throw new UnsupportedProjectException("Aucun pom.xml à la racine.");
    };

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(failures()).containsExactly("Aucun pom.xml à la racine.");
    assertThat(sandboxJava).isNull();
    assertThat(usedDirectories.getFirst()).doesNotExist();
  }

  @Test
  void stopsBeforeTheBuildWhenGqsYmlIsRefused() {
    detector = sources -> {
      throw new InvalidProjectConfigurationException("gqs.yml : clé inconnue.");
    };

    assertThat(run(found, "analyse", URL)).isEqualTo(1);
    assertThat(err.toString()).contains("gqs.yml : clé inconnue.");
  }

  @Test
  void givesTheWebModulesOfTheProjectToTheAnalysis() {
    detector = sources -> new ProjectDescription(JavaRuntime.JAVA_21, DetectionSource.POM, List.of(),
        List.of("modules/web"));

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isZero();
    assertThat(analysed).singleElement().satisfies(request -> assertThat(request.webModules())
        .containsExactly("modules/web"));
  }

  @Test
  void showsTheReportOfSonarAfterTheBuild() {
    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isZero();
    assertThat(out.toString()).contains("barrière « GQS » réussie", "Couverture  : 97,3 %", "Duplication : 0,5 %",
        "17465 lignes (java 17465)", "Par langage : java 97,0 %", "Bugs 2, vulnérabilités 1, points sensibles à revoir 3",
        "fiabilité A, sécurité D, maintenabilité B", "http://localhost:9000/d");
    assertThat(analysed).singleElement().satisfies(request -> {
      assertThat(request.repository()).hasToString("owner/repo");
      assertThat(request.commit()).isEqualTo(COMMIT);
      assertThat(request.sources()).isEqualTo(usedDirectories.getFirst());
      assertThat(request.outputs()).isNotNull();
    });
  }

  @Test
  void aRefusedGateIsShownWithItsFailedConditionsAndRejectsTheRepository() {
    sonarReport = () -> report(GateStatus.FAILED, Optional.of(42.0), List.of(
        new GateCondition("coverage", false, "42.0", "70"),
        new GateCondition("duplicated_lines_density", true, "0.5", "3"),
        new GateCondition("bugs", false, "", "0")));

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(out.toString()).contains("barrière « GQS » refusée", "refusée : coverage = 42.0 (seuil 70)",
        "refusée : bugs = aucune mesure (seuil 0)", "Verdict : refusé",
        "global / gate : échec : coverage = 42.0 (seuil 70) ; bugs = aucune mesure (seuil 0)",
        "global / coverage : échec (42,0 %, minimum 80,0 %)").doesNotContain("duplicated_lines_density =");
  }

  /** Une map ordonnée : l'ordre de {@code Map.of} change d'un lancement à l'autre et rendrait l'affichage instable. */
  private static Map<String, CoverageCounts> orderedCoverages() {
    Map<String, CoverageCounts> coverages = new LinkedHashMap<>();
    coverages.put("java", new CoverageCounts(100, 3));
    coverages.put("ts", new CoverageCounts(50, 40));
    return coverages;
  }

  @Test
  void aPoorlyTestedTechnologyRejectsTheRepositoryEvenWhenTheGlobalCoverageIsEnough() {
    sonarReport = () -> new QualityReport(GateStatus.PASSED, List.of(),
        new QualityMeasures(Optional.of(97.3), 0.5, 100, 0, 0, 0, Rating.A, Rating.A, Rating.A,
            Map.of("java", 80, "ts", 20), orderedCoverages()),
        "http://localhost:9000/d");

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(out.toString()).contains("Par langage : java 97,0 %, ts 20,0 %", "Verdict : refusé",
        "typescript / coverage : échec (20,0 %, minimum 80,0 %)").doesNotContain("java / coverage");
  }

  @Test
  void saysThatTheCoverageIsAbsentAndTheVerdictUncertain() {
    sonarReport = () -> report(GateStatus.PASSED, Optional.empty(), List.of());

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(out.toString()).contains("Couverture  : absente", "Verdict : incertain",
        "global / coverage : non évalué : aucun rapport de couverture lu");
  }

  @Test
  void looksForSecretsInTheFrozenCloneAndSaysSo() {
    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isZero();
    assertThat(scannedForSecrets).containsExactly(usedDirectories.getFirst());
    assertThat(out.toString()).contains("Secrets : aucun trouvé (Gitleaks ; 12 fichiers copiés pour la recherche)");
  }

  @Test
  void anEmptyCopyIsNotCleanItIsNotEvaluated() {
    secretFindings = () -> SecretFindings.none(0);

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(out.toString()).contains("Secrets : non évalués (aucun fichier copié pour la recherche)",
        "Verdict : incertain");
  }

  @Test
  void oneFileIsInTheSingularOnScreen() {
    secretFindings = () -> SecretFindings.none(1);

    run(found, "analyse", URL);

    assertThat(out.toString()).contains("Secrets : aucun trouvé (Gitleaks ; 1 fichier copié pour la recherche)");
  }

  @Test
  void aSecretRejectsTheRepositoryWithoutShowingItsValue() throws IOException {
    secretFindings = () -> SecretFindings.found(List.of(new SecretFinding("aws-access-token", "conf.properties", 3)), 12);
    Path file = parent.resolve("verdict.json");

    int exitCode = run(found, "analyse", URL, "--json", file.toString());

    assertThat(exitCode).isEqualTo(1);
    assertThat(out.toString()).contains("Secrets : trouvés, voir le verdict", "Verdict : refusé",
        "global / secrets : échec : secrets trouvés : aws-access-token conf.properties:3");
    assertThat(Files.readString(file)).contains("\"secrets\"", "FAILED", "REJECTED");
  }

  @Test
  void aSearchThatCannotBeDoneMakesTheVerdictUncertainAndKeepsTheReport() throws IOException {
    secretFindings = () -> {
      throw new AnalysisException("Gitleaks a échoué (code 1).");
    };
    Path file = parent.resolve("verdict.json");

    int exitCode = run(found, "analyse", URL, "--json", file.toString());

    assertThat(exitCode).isEqualTo(1);
    assertThat(out.toString()).contains("Secrets : non évalués (recherche impossible : Gitleaks a échoué (code 1).)",
        "Verdict : incertain", "global / secrets : non évalué");
    assertThat(Files.readString(file)).contains("NOT_EVALUATED", "UNCERTAIN");
  }

  @Test
  void aMissingDockerMakesTheSecretSearchNotEvaluatedInsteadOfCrashing() {
    secretFindings = () -> {
      throw new SandboxException("La commande docker ne peut pas être lancée", new java.io.IOException("absent"));
    };

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(out.toString()).contains("Secrets : non évalués", "Verdict : incertain");
  }

  @Test
  void cancelsTheSecretSearchWhenTheProgramIsStopped() {
    secretFindings = () -> {
      Cleanup.runPending();
      return SecretFindings.none(12);
    };

    run(found, "analyse", URL);

    assertThat(secretScansCancelled).isEqualTo(1);
  }

  @Test
  void looksForVulnerableLibrariesInTheFrozenCloneAndSaysSo() {
    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isZero();
    assertThat(scannedForLibraries).containsExactly(usedDirectories.getFirst());
    assertThat(out.toString()).contains(
        "Bibliothèques : aucune faille haute ou critique (Trivy ; 12 fichiers copiés pour la recherche)");
  }

  @Test
  void aVulnerableLibraryRejectsTheRepository() throws IOException {
    libraryFindings = () -> LibraryFindings.found(
        List.of(new LibraryFinding("CVE-2021-44228", "org.apache.logging.log4j:log4j-core", true)), 12);
    Path file = parent.resolve("verdict.json");

    int exitCode = run(found, "analyse", URL, "--json", file.toString());

    assertThat(exitCode).isEqualTo(1);
    assertThat(out.toString()).contains("Bibliothèques : vulnérables, voir le verdict", "Verdict : refusé",
        "global / libraries : échec : bibliothèques vulnérables : CVE-2021-44228"
            + " org.apache.logging.log4j:log4j-core (critique)");
    assertThat(Files.readString(file)).contains("\"libraries\"", "FAILED", "REJECTED");
  }

  @Test
  void aLibrarySearchThatCannotBeDoneMakesTheVerdictUncertainAndKeepsTheOtherChecks() throws IOException {
    libraryFindings = () -> {
      throw new AnalysisException("Trivy a échoué (code 1).");
    };
    Path file = parent.resolve("verdict.json");

    int exitCode = run(found, "analyse", URL, "--json", file.toString());

    assertThat(exitCode).isEqualTo(1);
    assertThat(out.toString()).contains("Bibliothèques : non évaluées (recherche impossible : Trivy a échoué (code 1).)",
        "Verdict : incertain", "Secrets : aucun trouvé");
    assertThat(Files.readString(file)).contains("NOT_EVALUATED", "UNCERTAIN");
  }

  @Test
  void anEmptyCopyIsNotAHealthyLibraryListItIsNotEvaluated() {
    libraryFindings = () -> LibraryFindings.none(0);

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(out.toString()).contains("Bibliothèques : non évaluées (aucun fichier copié pour la recherche)",
        "Verdict : incertain");
  }

  @Test
  void aMissingDockerMakesTheLibrarySearchNotEvaluatedInsteadOfCrashing() {
    libraryFindings = () -> {
      throw new SandboxException("La commande docker ne peut pas être lancée", new java.io.IOException("absent"));
    };

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(out.toString()).contains("Bibliothèques : non évaluées", "Verdict : incertain");
  }

  @Test
  void cancelsTheLibrarySearchWhenTheProgramIsStopped() {
    libraryFindings = () -> {
      Cleanup.runPending();
      return LibraryFindings.none(12);
    };

    run(found, "analyse", URL);

    assertThat(libraryScansCancelled).isEqualTo(1);
  }

  @Test
  void looksForSecurityProblemsInTheClassesTheBuildProducedAndSaysSo() {
    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isZero();
    assertThat(scannedForCodeProblems).hasSize(1).first().isNotNull();
    assertThat(out.toString()).contains(
        "Code Java : aucun problème de sécurité (SpotBugs ; 30 classes lues pour la recherche)");
  }

  @Test
  void aHighSecurityProblemInTheCodeRejectsTheRepository() throws IOException {
    codeFindings = () -> CodeFindings.found(1, 0,
        List.of(new CodeFinding("SQL_INJECTION_JDBC", "com.example.Dao:42", true)), 30);
    Path file = parent.resolve("verdict.json");

    int exitCode = run(found, "analyse", URL, "--json", file.toString());

    assertThat(exitCode).isEqualTo(1);
    assertThat(out.toString()).contains("Code Java : problèmes de sécurité, voir le verdict", "Verdict : refusé",
        "java / security : échec : 1 problème de sécurité de priorité haute : SQL_INJECTION_JDBC com.example.Dao:42");
    assertThat(Files.readString(file)).contains("\"security\"", "FAILED", "REJECTED");
  }

  @Test
  void aMediumSecurityProblemIsAWarningThatStillPublishes() throws IOException {
    codeFindings = () -> CodeFindings.found(0, 1,
        List.of(new CodeFinding("REDOS", "com.example.GitRef:24", false)), 30);
    Path file = parent.resolve("verdict.json");

    int exitCode = run(found, "analyse", URL, "--json", file.toString());

    assertThat(exitCode).isZero();
    assertThat(out.toString()).contains("Code Java : des avertissements, voir le verdict",
        "Verdict : publiable avec avertissements",
        "java / security : avertissement : 1 problème de sécurité de priorité moyenne à relire : REDOS "
            + "com.example.GitRef:24");
    assertThat(Files.readString(file)).contains("\"format\" : 2", "WARNING", "PUBLISHABLE_WITH_WARNINGS");
  }

  @Test
  void aCodeSearchThatCannotBeDoneMakesTheVerdictUncertainAndKeepsTheOtherChecks() throws IOException {
    codeFindings = () -> {
      throw new AnalysisException("SpotBugs a échoué (code 123).");
    };
    Path file = parent.resolve("verdict.json");

    int exitCode = run(found, "analyse", URL, "--json", file.toString());

    assertThat(exitCode).isEqualTo(1);
    assertThat(out.toString()).contains("Code Java : non évalué (recherche impossible : SpotBugs a échoué (code 123).)",
        "Verdict : incertain", "Secrets : aucun trouvé", "Bibliothèques : aucune faille");
    assertThat(Files.readString(file)).contains("NOT_EVALUATED", "UNCERTAIN");
  }

  @Test
  void noClassReadIsNotAHealthyCodeItIsNotEvaluated() {
    codeFindings = () -> CodeFindings.none(0);

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(out.toString()).contains("Code Java : non évalué (aucune classe lue pour la recherche)",
        "Verdict : incertain");
  }

  @Test
  void aMissingDockerMakesTheCodeSearchNotEvaluatedInsteadOfCrashing() {
    codeFindings = () -> {
      throw new SandboxException("La commande docker ne peut pas être lancée", new java.io.IOException("absent"));
    };

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(out.toString()).contains("Code Java : non évalué", "Verdict : incertain");
  }

  @Test
  void cancelsTheCodeSearchWhenTheProgramIsStopped() {
    codeFindings = () -> {
      Cleanup.runPending();
      return CodeFindings.none(30);
    };

    run(found, "analyse", URL);

    assertThat(codeScansCancelled).isEqualTo(1);
  }

  @Test
  void aPublishableRepositoryExitsWithZero() {
    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isZero();
    assertThat(out.toString()).contains("Verdict : publiable").doesNotContain("Verdict JSON");
  }

  @Test
  void writesTheVerdictAsJsonInTheRequestedFile() throws IOException {
    Path file = parent.resolve("verdict.json");

    int exitCode = run(found, "analyse", URL, "--json", file.toString());

    assertThat(exitCode).isZero();
    assertThat(out.toString()).contains("Verdict JSON : " + file);
    assertThat(Files.readString(file)).contains("\"format\"", "\"verdict\"", "PUBLISHABLE", "b9f40e4b637c", "owner/repo");
  }

  @Test
  void theJsonOfARejectedRepositoryTellsWhy() throws IOException {
    sonarReport = () -> report(GateStatus.FAILED, Optional.of(42.0), List.of(
        new GateCondition("coverage", false, "42.0", "70")));
    Path file = parent.resolve("verdict.json");

    int exitCode = run(found, "analyse", URL, "--json", file.toString());

    assertThat(exitCode).isEqualTo(1);
    assertThat(Files.readString(file)).contains("REJECTED", "FAILED", "coverage = 42.0 (seuil 70)");
  }

  @Test
  void anOldJsonFileDoesNotSurviveAnAnalysisThatFailsBeforeTheVerdict() throws IOException {
    Path file = parent.resolve("verdict.json");
    Files.writeString(file, "verdict d'un autre commit");
    recipe = (session, project) -> new BuildResult(BuildStatus.BUILD_FAILED, "échec");

    int exitCode = run(found, "analyse", URL, "--json", file.toString());

    assertThat(exitCode).isEqualTo(1);
    assertThat(file).doesNotExist();
  }

  @Test
  void aJsonFileThatCannotBeWrittenIsAFailure() {
    Path file = parent.resolve("absent").resolve("verdict.json");

    int exitCode = run(found, "analyse", URL, "--json", file.toString());

    assertThat(exitCode).isEqualTo(1);
    assertThat(err.toString()).contains("Le fichier JSON n'a pas pu être écrit");
  }

  @Test
  void stopsBeforeTheCloneWhenSonarIsNotReady() {
    notReady = new AnalysisException("Sonar est injoignable.");

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(failures()).containsExactly("Sonar est injoignable.");
    assertThat(requestedRefs).isEmpty();
    assertThat(sandboxJava).isNull();
  }

  @Test
  void doesNotAskSonarWhenTheBuildFails() {
    recipe = (session, project) -> new BuildResult(BuildStatus.BUILD_FAILED, "échec");

    assertThat(run(found, "analyse", URL)).isEqualTo(1);
    assertThat(analysed).isEmpty();
    assertThat(out.toString()).doesNotContain("Sonar");
  }

  @Test
  void explainsAnAnalysisThatFailsAndDestroysTheSandbox() {
    sonarReport = () -> {
      throw new AnalysisException("Le scanner Sonar a échoué (code 3).");
    };

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(failures()).containsExactly("Le scanner Sonar a échoué (code 3).");
    assertThat(destroyedSandboxes).isEqualTo(1);
  }

  @Test
  void staysQuietAboutAnAnalysisStoppedByAnInterruption() {
    sonarReport = () -> {
      interruption.hook().run();
      throw new AnalysisException("Le scanner Sonar a échoué (code 137).");
    };

    int exitCode = run(found, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(failures()).containsExactly("Analyse interrompue : nettoyage en cours.");
  }

  @Test
  void cancelsTheAnalysisWhenTheProgramIsStopped() {
    sonarReport = () -> {
      Cleanup.runPending();
      return report(GateStatus.PASSED, Optional.of(97.3), List.of());
    };

    run(found, "analyse", URL);

    assertThat(cancelled).isEqualTo(1);
  }

  @Test
  void withoutATokenTheCommandSaysSoBeforeAnyWork() {
    CodeAnalyser missing = new MissingTokenAnalyser();

    assertThatThrownBy(missing::checkReady).isInstanceOf(AnalysisException.class)
        .hasMessageContaining("GQS_SONAR_TOKEN");
    assertThatThrownBy(() -> missing.analyse(null)).isInstanceOf(AnalysisException.class);
    missing.cancel();
  }

  @Test
  void analysesTheRequestedReference() {
    int exitCode = run(found, "analyse", URL, "--ref", "v1.0");

    assertThat(exitCode).isZero();
    assertThat(requestedRefs).containsExactly(new GitRef("v1.0"));
    assertThat(usedDirectories.getFirst()).hasParentRaw(parent.resolve("temporary"));
    assertThat(requestedBeforeCleanup).as("un seul ménage, avant le clone").containsExactly(0);
  }

  @Test
  void keepsTheCloneOnDemandAndSaysWhere() throws IOException {
    int exitCode = run(found, "analyse", URL, "--keep");

    Path directory = usedDirectories.getFirst();
    assertThat(exitCode).isZero();
    assertThat(directory).isDirectory().hasParent(parent.resolve("kept"));
    assertThat(out.toString()).contains(directory.toString());
    Files.delete(directory);
  }

  @Test
  void explainsInOneLineThatTheRepositoryDoesNotExist() {
    SourceRepository missing = (url, ref, directory) -> {
      usedDirectories.add(directory);
      throw new RepositoryNotFoundException(url, new IllegalStateException("404"));
    };

    int exitCode = run(missing, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(failures()).containsExactly("Dépôt introuvable ou privé : owner/repo");
    assertThat(usedDirectories.getFirst()).doesNotExist();
  }

  @Test
  void explainsThatTheReferenceDoesNotExist() {
    SourceRepository withoutTheRef = (url, ref, directory) -> {
      throw new UnknownRefException(url, ref);
    };

    int exitCode = run(withoutTheRef, "analyse", URL, "--ref", "nowhere");

    assertThat(exitCode).isEqualTo(1);
    assertThat(err.toString()).contains("nowhere");
  }

  @Test
  void keepsTheStackTraceOfAnUnexpectedError() {
    SourceRepository broken = (url, ref, directory) -> {
      throw new IllegalStateException("panne imprévue");
    };

    int exitCode = run(broken, "analyse", URL);

    assertThat(exitCode).isEqualTo(1);
    assertThat(err.toString()).contains("panne imprévue", "at com.kycox.gqs.cli");
  }

  @Test
  void refusesAnAddressThatIsNotAGitHubRepository() {
    int exitCode = run(found, "analyse", "file:///etc");

    assertThat(exitCode).isEqualTo(2);
    assertThat(err.toString()).contains("Adresse refusée", "Usage:");
    assertThat(requestedRefs).isEmpty();
  }

  @Test
  void refusesAReferenceThatLooksLikeAnOption() {
    int exitCode = run(found, "analyse", URL, "--ref=--upload-pack");

    assertThat(exitCode).isEqualTo(2);
    assertThat(err.toString()).contains("Référence Git refusée");
  }

  @Test
  void refusesAnUnknownOption() {
    assertThat(run(found, "analyse", URL, "--nope")).isEqualTo(2);
  }

  @Test
  void assemblesTheRealAdapters() {
    CommandLine command = GqsCommand.assembled().setOut(new PrintWriter(out, true));

    assertThat(command.execute("analyse", "--help")).isZero();
    assertThat(out.toString()).contains("bac à sable");
  }

  @Test
  void writesInTheEncodingOfTheTerminal() {
    ByteArrayOutputStream console = new ByteArrayOutputStream();

    GqsCommand.consoleWriter(console, "IBM850").println("é");

    assertThat(console.toByteArray()).startsWith((byte) 0x82);
  }

  @Test
  void asksForASubcommand() {
    assertThat(run(found)).isEqualTo(2);
    assertThat(err.toString()).contains("analyse");
  }

  @Test
  void explainsHowToUseTheSubcommand() {
    int exitCode = run(found, "analyse", "--help");

    assertThat(exitCode).isZero();
    assertThat(out.toString()).contains("Affiche cette aide.", "--keep", "--ref");
    assertThat(requestedRefs).isEmpty();
  }

  @Test
  void triesAgainWhenAFileIsStillInUse() {
    LocalWorkingDirectories real = new LocalWorkingDirectories(parent.resolve("kept"), parent.resolve("temporary"));
    AtomicInteger attempts = new AtomicInteger();
    WorkingDirectories busy = new WorkingDirectories() {
      @Override
      public Path createKept() throws IOException {
        return real.createKept();
      }

      @Override
      public Path createTemporary() throws IOException {
        return real.createTemporary();
      }

      @Override
      public void delete(Path directory) throws IOException {
        if (attempts.incrementAndGet() < 3) {
          throw new IOException("fichier occupé");
        }
        real.delete(directory);
      }
    };

    int exitCode = run(found, busy, "analyse", URL);

    assertThat(exitCode).isZero();
    assertThat(failures()).isEmpty();
    assertThat(usedDirectories.getFirst()).doesNotExist();
  }

  @Test
  void onlyWarnsWhenTheCloneCannotBeRemoved() throws IOException {
    LocalWorkingDirectories real = new LocalWorkingDirectories(parent.resolve("kept"), parent.resolve("temporary"));
    WorkingDirectories stubborn = new WorkingDirectories() {
      @Override
      public Path createKept() throws IOException {
        return real.createKept();
      }

      @Override
      public Path createTemporary() throws IOException {
        return real.createTemporary();
      }

      @Override
      public void delete(Path directory) throws IOException {
        throw new IOException("fichier occupé");
      }
    };

    int exitCode = run(found, stubborn, "analyse", URL);

    assertThat(exitCode).isZero();
    assertThat(err.toString()).contains("non supprimé", "fichier occupé");
    Files.delete(usedDirectories.getFirst());
  }

  private int run(SourceRepository source, String... arguments) {
    return run(source, new LocalWorkingDirectories(parent.resolve("kept"), parent.resolve("temporary")), arguments);
  }

  private int run(SourceRepository source, WorkingDirectories directories, String... arguments) {
    CommandLine command = GqsCommand.commandLine(new Adapters(source, detector, sandbox, recipe, analyser, new SecurityScanners(secretScanner, libraryScanner, codeScanner), directories, notice -> {
          interruption = Interruption.watch(notice);
          return interruption;
        }, new PostgresProjectQueue(TestDatabase.emptied().settings(parent)), new ForbiddenJournal(), new AnalysisLock(parent.resolve("analyse.lock")), () -> requestedBeforeCleanup.add(requestedRefs.size()), WatchPauses.DEFAULTS, null))
        .setOut(new PrintWriter(out, true))
        .setErr(new PrintWriter(err, true));
    return command.execute(arguments);
  }

  /** {@code gqs analyse} n'a pas de demande à suivre : il ne note aucune étape dans la file. */
  private static final class ForbiddenJournal implements StepJournal {

    @Override
    public void startStep(long requestId, AnalysisStep step) {
      throw new AssertionError("étape notée : " + step);
    }

    @Override
    public void finishStep(long requestId) {
      throw new AssertionError("fin d'étape notée");
    }
  }
}
