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
package com.kycox.gqs.adapters.gitleaks;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.kycox.gqs.adapters.docker.ProcessDockerCli;
import com.kycox.gqs.adapters.docker.RealDocker;
import com.kycox.gqs.adapters.sandbox.ResourceLimits;
import com.kycox.gqs.core.SecretFindings;
import com.kycox.gqs.core.StepResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * La copie des sources d'origine, essayée avec un vrai Docker (image {@code alpine:3} à la place de Gitleaks, qui est
 * plus lourd). Sautée s'il n'y a pas de Docker ; la CI en a un.
 */
class GitleaksRealDockerTest {

  private static final Duration TIMEOUT = Duration.ofMinutes(5);

  @TempDir
  Path clone;

  @Test
  void copiesTheSourcesWithoutGitNorGitleaksSettingsAndWritesOurOwn() throws IOException {
    assumeTrue(RealDocker.runsLinuxContainers(), "Docker absent : copie non essayée");
    Files.createDirectories(clone.resolve(".git"));
    Files.writeString(clone.resolve(".git").resolve("config"), "[core]");
    Files.writeString(clone.resolve(".gitleaks.toml"), "[allowlist]\npaths = ['.*']");
    Files.writeString(clone.resolve(".gitleaksignore"), "tout:ignorer:1");
    Files.createDirectories(clone.resolve("module"));
    Files.writeString(clone.resolve("module").resolve("Main.java"), "class Main {}");
    List<String> warnings = new ArrayList<>();
    GitleaksContainer container = new GitleaksContainer(new ProcessDockerCli(List.of("docker")),
        GitleaksSettings.defaults(), new ResourceLimits("256m", 1, 64), warnings::add);
    String name = "gqs-test" + System.nanoTime();

    try {
      assertThat(container.copySources(name, clone, "alpine:3")).isEqualTo(1);

      StepResult seen = RealDocker.run(TIMEOUT, "run", "--rm", "--network", "none", "--volume",
          name + "-gl:/scan:ro", "alpine:3", "sh", "-c",
          "find /scan -exec stat -c '%n %u' {} + | sort; cat /scan/src/module/Main.java /scan/gqs.toml"
              + " /scan/report.tmpl");
      assertThat(seen.output()).contains("/scan/src/module/Main.java 1000", "/scan/empty 1000",
          "/scan/gqs.toml 1000", "class Main {}", "useDefault = true",
          "{{ range . }}{{ .RuleID }}|{{ .File }}|{{ .StartLine }}");
      assertThat(seen.output()).doesNotContain(".git").doesNotContain("allowlist")
          .doesNotContain("/scan/src/.gitleaks");
    } finally {
      container.destroy(name);
    }

    assertThat(RealDocker.run(TIMEOUT, "volume", "inspect", name + "-gl").succeeded()).isFalse();
    assertThat(warnings).isEmpty();
  }

  /**
   * Le vrai Gitleaks sur un dépôt qui essaie de cacher ses secrets. La clé est coupée en deux dans ce fichier : le
   * dépôt de GQS est lui-même surveillé par Gitleaks.
   */
  @Test
  void findsTheSecretsARepositoryTriesToHideAndSaysNothingOnACleanOne() throws IOException {
    assumeTrue(RealDocker.runsLinuxContainers(), "Docker absent : Gitleaks non essayé");
    assumeTrue(RealDocker.run(TIMEOUT, "pull", GitleaksSettings.defaults().image()).succeeded(),
        "Image de Gitleaks introuvable : non essayé");
    String key = "aws_access_key_id = AKIA" + "IOSFODNN7ABCDEFG";
    Files.createDirectories(clone.resolve("vendor"));
    Files.createDirectories(clone.resolve("mon dossier"));
    Files.writeString(clone.resolve("vendor").resolve("v.properties"), key);
    Files.writeString(clone.resolve("mon dossier").resolve("c l.properties"), key);
    Files.writeString(clone.resolve("allow.properties"), key + " gitleaks:allow");
    Files.writeString(clone.resolve("lock.properties"), key);
    Files.writeString(clone.resolve(".gitleaks.toml"), "[allowlist]\npaths = ['.*']");
    Files.writeString(clone.resolve(".gitleaksignore"), "lock.properties:aws-access-token:1");
    GitleaksSecretScanner scanner = GitleaksSecretScanner.create(GitleaksSettings.defaults(),
        new ResourceLimits("1g", 2, 256), warning -> { });

    SecretFindings findings = scanner.scan(clone);

    assertThat(findings.found()).isTrue();
    assertThat(findings.examples()).extracting(example -> example.file()).containsExactlyInAnyOrder(
        "vendor/v.properties", "mon dossier/c l.properties", "allow.properties", "lock.properties");
    assertThat(findings.filesCopied()).isEqualTo(4);
    assertThat(findings.examples()).allMatch(example -> example.line() == 1
        && example.rule().equals("aws-access-token"));
    assertThat(findings.toString()).doesNotContain("IOSFODNN7ABCDEFG");
  }

  @Test
  void aCleanRepositoryHasNoSecret(@TempDir Path clean) throws IOException {
    assumeTrue(RealDocker.runsLinuxContainers(), "Docker absent : Gitleaks non essayé");
    assumeTrue(RealDocker.run(TIMEOUT, "pull", GitleaksSettings.defaults().image()).succeeded(),
        "Image de Gitleaks introuvable : non essayé");
    Files.writeString(clean.resolve("Main.java"), "class Main { int x = 1; }");

    SecretFindings findings = GitleaksSecretScanner.create(GitleaksSettings.defaults(),
        new ResourceLimits("1g", 2, 256), warning -> { }).scan(clean);

    assertThat(findings).isEqualTo(SecretFindings.none(1));
  }
}
