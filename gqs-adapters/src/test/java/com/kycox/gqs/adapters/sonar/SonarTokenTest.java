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
package com.kycox.gqs.adapters.sonar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;

class SonarTokenTest {

  @Test
  void isNeverWrittenOut() {
    assertThat(new SonarToken("squ_secret")).hasToString("SonarToken[***]");
  }

  @Test
  void isReadFromTheEnvironment() {
    assertThat(SonarToken.fromEnvironment(Map.of("GQS_SONAR_TOKEN", " squ_abc \n")))
        .contains(new SonarToken("squ_abc"));
  }

  @Test
  void isAbsentWhenTheVariableIsMissingOrBlank() {
    assertThat(SonarToken.fromEnvironment(Map.of())).isEmpty();
    assertThat(SonarToken.fromEnvironment(Map.of("GQS_SONAR_TOKEN", "  "))).isEmpty();
    assertThat(SonarToken.fromEnvironment(Map.of("SONAR_TOKEN", "squ_admin"))).isEmpty();
  }

  @Test
  void refusesAnEmptyValue() {
    assertThatThrownBy(() -> new SonarToken("")).isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new SonarToken(null)).isInstanceOf(IllegalArgumentException.class);
  }
}
