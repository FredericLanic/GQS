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

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.kycox.gqs.adapters.docker.ProcessDockerCli;
import com.tngtech.archunit.core.importer.ImportOption.DoNotIncludeTests;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Règles d'architecture de GQS. Vérifiées depuis gqs-cli, qui voit tous les modules sauf gqs-web, qui a son propre test.
 */
@AnalyzeClasses(packages = "com.kycox.gqs", importOptions = DoNotIncludeTests.class)
class ArchitectureTest {

  @ArchTest
  static final ArchRule CORE_DEPENDS_ONLY_ON_THE_JDK =
      noClasses()
          .that().resideInAPackage("com.kycox.gqs.core..")
          .should().dependOnClassesThat().resideOutsideOfPackages("com.kycox.gqs.core..", "java..", "javax.crypto..");

  @ArchTest
  static final ArchRule ADAPTERS_DO_NOT_DEPEND_ON_THE_COMMAND_LINE =
      noClasses()
          .that().resideInAPackage("com.kycox.gqs.adapters..")
          .should().dependOnClassesThat().resideInAPackage("com.kycox.gqs.cli..");

  /** Le jeton Sonar n'est connu que de l'adaptateur Sonar : le bac à sable et Docker ne le voient jamais. */
  @ArchTest
  static final ArchRule THE_SANDBOX_NEVER_SEES_THE_SONAR_TOKEN =
      noClasses()
          .that().resideInAnyPackage("com.kycox.gqs.adapters.sandbox..", "com.kycox.gqs.adapters.docker..",
              "com.kycox.gqs.adapters.maven..", "com.kycox.gqs.adapters.gitleaks..",
              "com.kycox.gqs.adapters.trivy..", "com.kycox.gqs.adapters.spotbugs..",
              "com.kycox.gqs.adapters.queue..", "com.kycox.gqs.adapters.database..",
              "com.kycox.gqs.adapters.account..", "com.kycox.gqs.adapters.password..")
          .should().dependOnClassesThat().resideInAPackage("com.kycox.gqs.adapters.sonar..");

  /** Chaque outil de confiance est seul avec son conteneur : ni Sonar ni Gitleaks ne se connaissent. */
  @ArchTest
  static final ArchRule SONAR_DOES_NOT_KNOW_GITLEAKS =
      noClasses()
          .that().resideInAPackage("com.kycox.gqs.adapters.sonar..")
          .should().dependOnClassesThat().resideInAPackage("com.kycox.gqs.adapters.gitleaks..");

  /** Pas de cycle entre paquets : Docker est en bas, le bac à sable et la copie de confiance au-dessus. */
  @ArchTest
  static final ArchRule DOCKER_IS_BELOW_SANDBOX_AND_TRUSTED_COPY =
      noClasses()
          .that().resideInAPackage("com.kycox.gqs.adapters.docker..")
          .should().dependOnClassesThat().resideInAnyPackage("com.kycox.gqs.adapters.sandbox..",
              "com.kycox.gqs.adapters.trusted..");

  @ArchTest
  static final ArchRule SONAR_DOES_NOT_KNOW_TRIVY =
      noClasses()
          .that().resideInAPackage("com.kycox.gqs.adapters.sonar..")
          .should().dependOnClassesThat().resideInAPackage("com.kycox.gqs.adapters.trivy..");

  @ArchTest
  static final ArchRule GITLEAKS_AND_TRIVY_DO_NOT_KNOW_EACH_OTHER =
      noClasses()
          .that().resideInAPackage("com.kycox.gqs.adapters.gitleaks..")
          .should().dependOnClassesThat().resideInAPackage("com.kycox.gqs.adapters.trivy..");

  @ArchTest
  static final ArchRule TRIVY_DOES_NOT_KNOW_GITLEAKS =
      noClasses()
          .that().resideInAPackage("com.kycox.gqs.adapters.trivy..")
          .should().dependOnClassesThat().resideInAPackage("com.kycox.gqs.adapters.gitleaks..");

  /** SpotBugs lit le volume du build : il ne connaît ni Gitleaks ni Trivy (et eux ne le connaissent pas). */
  @ArchTest
  static final ArchRule SPOTBUGS_DOES_NOT_KNOW_THE_OTHER_TOOLS =
      noClasses()
          .that().resideInAPackage("com.kycox.gqs.adapters.spotbugs..")
          .should().dependOnClassesThat().resideInAnyPackage("com.kycox.gqs.adapters.gitleaks..",
              "com.kycox.gqs.adapters.trivy..", "com.kycox.gqs.adapters.sonar..");

  @ArchTest
  static final ArchRule THE_OTHER_TOOLS_DO_NOT_KNOW_SPOTBUGS =
      noClasses()
          .that().resideInAnyPackage("com.kycox.gqs.adapters.gitleaks..", "com.kycox.gqs.adapters.trivy..",
              "com.kycox.gqs.adapters.sonar..")
          .should().dependOnClassesThat().resideInAPackage("com.kycox.gqs.adapters.spotbugs..");

  /** Tout objet Docker porte l'étiquette de son créateur : un outil ne lance pas la commande sans elle (D60). */
  @ArchTest
  static final ArchRule DOCKER_IS_ONLY_USED_WITH_LABELS =
      noClasses()
          .that().resideOutsideOfPackage("com.kycox.gqs.adapters.docker..")
          .should().dependOnClassesThat().haveFullyQualifiedName(ProcessDockerCli.class.getName());

  @ArchTest
  static final ArchRule MODULES_HAVE_NO_CYCLE =
      slices().matching("com.kycox.gqs.(*)..").should().beFreeOfCycles();
}
