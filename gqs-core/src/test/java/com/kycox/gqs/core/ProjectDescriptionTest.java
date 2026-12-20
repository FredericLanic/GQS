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
  @ValueSource(strings = {"", "-D", "a b", "a,b", "!ci", "a;b", "$(x)"})
  void refusesAProfileThatCouldChangeTheMavenCommand(String profile) {
    List<String> profiles = List.of(profile);

    assertThatThrownBy(() -> new ProjectDescription(JavaRuntime.JAVA_21, DetectionSource.GQS_YML, profiles))
        .isInstanceOf(InvalidProjectConfigurationException.class);
  }
}
