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

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

class JavaRuntimeTest {

  @ParameterizedTest
  @CsvSource({"5,JAVA_17", "8,JAVA_17", "17,JAVA_17", "18,JAVA_21", "21,JAVA_21", "22,JAVA_25", "25,JAVA_25"})
  void choosesTheFirstSupportedJavaThatIsEnough(int required, JavaRuntime expected) {
    assertThat(JavaRuntime.forRequired(required)).isEqualTo(expected);
  }

  @Test
  void refusesAJavaNewerThanTheNewestSupported() {
    assertThatThrownBy(() -> JavaRuntime.forRequired(26))
        .isInstanceOf(UnsupportedProjectException.class)
        .hasMessageContaining("Java 26")
        .hasMessageContaining("Java 25");
  }

  @Test
  void defaultsToJava21() {
    assertThat(JavaRuntime.DEFAULT.version()).isEqualTo(21);
  }
}
