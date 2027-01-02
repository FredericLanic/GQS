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
package com.kycox.gqs.core.analysis;

import com.kycox.gqs.core.AnalyseRepository;
import com.kycox.gqs.core.AnalysisException;
import com.kycox.gqs.core.AnalysisRequest;
import com.kycox.gqs.core.AnalysisStep;
import com.kycox.gqs.core.BuildOutputs;
import com.kycox.gqs.core.BuildProject;
import com.kycox.gqs.core.BuildResult;
import com.kycox.gqs.core.BuildStatus;
import com.kycox.gqs.core.BuildStep;
import com.kycox.gqs.core.CheckResult;
import com.kycox.gqs.core.ClonedRepository;
import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.CodeFindings;
import com.kycox.gqs.core.CodeSecurityScanner;
import com.kycox.gqs.core.CommitSha;
import com.kycox.gqs.core.DetectionSource;
import com.kycox.gqs.core.GateStatus;
import com.kycox.gqs.core.JavaRuntime;
import com.kycox.gqs.core.Judgement;
import com.kycox.gqs.core.LibraryFindings;
import com.kycox.gqs.core.LibraryScanner;
import com.kycox.gqs.core.ProjectDescription;
import com.kycox.gqs.core.QualityMeasures;
import com.kycox.gqs.core.QualityReport;
import com.kycox.gqs.core.Rating;
import com.kycox.gqs.core.SandboxException;
import com.kycox.gqs.core.SandboxSession;
import com.kycox.gqs.core.SecretFindings;
import com.kycox.gqs.core.SecretScanner;
import com.kycox.gqs.core.StepResult;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/** Une analyse avec de faux outils, qui note dans l'ordre ce qu'elle annonce. */
final class AnalysisFixture implements AnalysisListener, StepTracker, StopSignal {

  static final CommitSha COMMIT = new CommitSha("0123456789012345678901234567890123456789");

  final List<String> events = new ArrayList<>();
  final List<CheckResult> checks = new ArrayList<>();
  BuildStatus build = BuildStatus.SUCCEEDED;
  boolean stopped;
  boolean sonarDown;
  boolean secretScannerDown;

  JudgeRepository analysis() {
    return new JudgeRepository(
        new AnalyseRepository((url, ref, directory) -> new ClonedRepository(url, COMMIT, directory),
            sources -> new ProjectDescription(JavaRuntime.JAVA_21, DetectionSource.POM, List.of())),
        new BuildProject((sources, java) -> new IdleSession(), (session, project) -> new BuildResult(build, "trace")),
        new FakeSonar(),
        new SecurityScanners(new FakeGitleaks(), new FakeTrivy(), new FakeSpotBugs()),
        (repository, commit, judgement, measures) -> "verdict " + judgement.verdict(),
        notice -> this,
        this);
  }

  @Override
  public <T> T during(AnalysisStep step, Supplier<T> work) {
    events.add("étape " + step);
    return work.get();
  }

  @Override
  public boolean happened() {
    return stopped;
  }

  @Override
  public void close() {
    events.add("fin de la surveillance");
  }

  @Override
  public void projectFetched(ClonedRepository repository, ProjectDescription project) {
    events.add("projet récupéré");
  }

  @Override
  public void buildSucceeded() {
    events.add("build réussi");
  }

  @Override
  public void buildFailed(String output, String reason) {
    events.add("build échoué : " + output + ", " + reason);
  }

  @Override
  public void sonarReported(QualityReport report) {
    events.add("rapport Sonar");
  }

  @Override
  public void secretsChecked(CheckResult check) {
    noteCheck("secrets", check);
  }

  @Override
  public void librariesChecked(CheckResult check) {
    noteCheck("bibliothèques", check);
  }

  @Override
  public void codeSecurityChecked(CheckResult check) {
    noteCheck("code", check);
  }

  @Override
  public void judged(Judgement judgement) {
    events.add("verdict");
  }

  @Override
  public void interrupting() {
    events.add("interruption");
  }

  private void noteCheck(String name, CheckResult check) {
    events.add(name);
    checks.add(check);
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
      // Toujours prêt.
    }

    @Override
    public QualityReport analyse(AnalysisRequest request) {
      if (sonarDown) {
        throw new AnalysisException("Sonar est injoignable");
      }
      return new QualityReport(GateStatus.PASSED, List.of(), new QualityMeasures(Optional.of(97.3), 0.5, 100, 0, 0, 0,
          Rating.A, Rating.A, Rating.A, Map.of("java", 100)), "http://localhost:9000/d");
    }

    @Override
    public void cancel() {
      // Rien à arrêter.
    }
  }

  private final class FakeGitleaks implements SecretScanner {

    @Override
    public SecretFindings scan(Path sources) {
      if (secretScannerDown) {
        throw new SandboxException("Docker ne répond pas", null);
      }
      return SecretFindings.none(12);
    }

    @Override
    public void cancel() {
      // Rien à arrêter.
    }
  }

  private static final class FakeTrivy implements LibraryScanner {

    @Override
    public LibraryFindings scan(Path sources) {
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
