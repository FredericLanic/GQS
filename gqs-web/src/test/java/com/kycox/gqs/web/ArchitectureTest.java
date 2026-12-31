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
package com.kycox.gqs.web;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.kycox.gqs.core.ProjectQueue;
import com.kycox.gqs.core.RequestRemoval;
import com.kycox.gqs.core.StepJournal;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.importer.ImportOption.DoNotIncludeTests;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import java.util.Set;

/** L'API ne touche qu'à la file : elle ne peut ni lancer une analyse, ni voir le jeton Sonar. */
@AnalyzeClasses(packages = "com.kycox.gqs.web", importOptions = DoNotIncludeTests.class)
class ArchitectureTest {

  /** Ce que le web demande à la file : la créer, la lire au démarrage, y ajouter. Le reste est à {@code gqs process}. */
  private static final Set<String> ALLOWED = Set.of("<init>", "find", "add");

  @ArchTest
  static final ArchRule THE_WEB_ONLY_USES_THE_QUEUE_AMONG_THE_ADAPTERS =
      noClasses()
          .that().resideInAPackage("com.kycox.gqs.web..")
          .should().dependOnClassesThat().resideInAPackage("com.kycox.gqs.cli..")
          .orShould().dependOnClassesThat(
              DescribedPredicate.describe("are adapters other than the queue, the database settings and GQS home",
                  type -> type.getPackageName().startsWith("com.kycox.gqs.adapters")
                      && !type.getPackageName().equals("com.kycox.gqs.adapters.queue")
                      && !type.getName().equals("com.kycox.gqs.adapters.database.DatabaseSettings")
                      && !type.getPackageName().equals("com.kycox.gqs.adapters.home")));

  @ArchTest
  static final ArchRule THE_READING_PAGES_CANNOT_CHANGE_THE_QUEUE =
      noClasses()
          .that().haveSimpleName("PagesController")
          .should().dependOnClassesThat().areAssignableTo(ProjectQueue.class)
          .orShould().dependOnClassesThat().areAssignableTo(RequestRemoval.class)
          .orShould().dependOnClassesThat().areAssignableTo(StepJournal.class);

  @ArchTest
  static final ArchRule THE_WEB_NEVER_PROCESSES_A_REQUEST =
      noClasses()
          .that().resideInAPackage("com.kycox.gqs.web..")
          .should().accessTargetWhere(
              DescribedPredicate.describe("the queue is asked for more than an addition",
                  access -> (access.getTargetOwner().isAssignableTo(ProjectQueue.class)
                      || access.getTargetOwner().isAssignableTo(StepJournal.class))
                      && !ALLOWED.contains(access.getName())));
}
