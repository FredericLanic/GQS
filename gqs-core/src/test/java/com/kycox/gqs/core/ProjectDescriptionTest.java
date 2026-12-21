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
package com.kycox.gqs.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ProjectDescriptionTest {

  @Test
  void keepsTheProfilesInOrder() {
    ProjectDescription project =
        new ProjectDescription(JavaRuntime.JAVA_21, DetectionSource.POM, List.of("ci", "release-1.0"));

    assertThat(project.mavenProfiles()).containsExactly("ci", "release-1.0");
  }

  @ParameterizedTest
  @ValueSource(strings = {".", "web", "modules/ladybug-web", "a_b/c.d-e"})
  void keepsAWebModuleWithASafeName(String module) {
    ProjectDescription project =
        new ProjectDescription(JavaRuntime.JAVA_21, DetectionSource.POM, List.of(), List.of(module));

    assertThat(project.webModules()).containsExactly(module);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "..", "../web", "a/../b", "/etc", "-Dx", ".hidden", "a b", "a,b", "a;b", "$(x)", "a//b",
      "a/"})
  void refusesAWebModuleWhoseNameCouldChangeTheScannerProperties(String module) {
    List<String> modules = List.of(module);

    assertThatThrownBy(() -> new ProjectDescription(JavaRuntime.JAVA_21, DetectionSource.POM, List.of(), modules))
        .isInstanceOf(InvalidProjectConfigurationException.class);
  }

  @Test
  void hasNoWebModuleByDefaultAndCanBeGivenSome() {
    ProjectDescription project = new ProjectDescription(JavaRuntime.JAVA_21, DetectionSource.POM, List.of("ci"));

    assertThat(project.webModules()).isEmpty();
    assertThat(project.withWebModules(List.of("web")))
        .isEqualTo(new ProjectDescription(JavaRuntime.JAVA_21, DetectionSource.POM, List.of("ci"), List.of("web")));
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "-D", "a b", "a,b", "!ci", "a;b", "$(x)"})
  void refusesAProfileThatCouldChangeTheMavenCommand(String profile) {
    List<String> profiles = List.of(profile);

    assertThatThrownBy(() -> new ProjectDescription(JavaRuntime.JAVA_21, DetectionSource.GQS_YML, profiles))
        .isInstanceOf(InvalidProjectConfigurationException.class);
  }
}
