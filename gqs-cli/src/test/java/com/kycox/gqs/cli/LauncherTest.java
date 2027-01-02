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

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class LauncherTest {

  private final ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
  private final PrintStream err = new PrintStream(errBytes, true, StandardCharsets.UTF_8);
  private final AtomicBoolean started = new AtomicBoolean();

  @ParameterizedTest
  @CsvSource({"1.8,8", "11,11", "17,17", "21,21", "25,25", "29,29", "25.0.1,25"})
  void readsTheMajorVersion(String specVersion, int expected) {
    assertThat(Launcher.majorVersion(specVersion)).isEqualTo(expected);
  }

  @Test
  void unreadableVersionsAreUnknown() {
    assertThat(Launcher.majorVersion(null)).isEqualTo(-1);
    assertThat(Launcher.majorVersion("abc")).isEqualTo(-1);
    assertThat(Launcher.majorVersion("")).isEqualTo(-1);
    assertThat(Launcher.majorVersion("1.")).isEqualTo(-1);
  }

  /** Garde-fou du pom : si Launcher n'est plus compilée pour Java 8, le message ne s'affichera jamais. */
  @Test
  void launcherIsCompiledForJava8() throws IOException {
    assertThat(compiledJavaVersion(Launcher.class)).isEqualTo(8);
  }

  /** GqsCommand est compilée avec {@code maven.compiler.release} : la version exigée doit être la même. */
  @Test
  void requiresTheJavaThatGqsIsCompiledFor() throws IOException {
    assertThat(Launcher.REQUIRED_JAVA).isEqualTo(compiledJavaVersion(GqsCommand.class));
  }

  /** La version de Java visée par une classe : le numéro de son format, moins 44 (Java 8 donne 52). */
  private static int compiledJavaVersion(Class<?> type) throws IOException {
    try (InputStream classFile = type.getResourceAsStream(type.getSimpleName() + ".class");
        DataInputStream in = new DataInputStream(classFile)) {
      in.skipBytes(6);
      return in.readUnsignedShort() - 44;
    }
  }

  @ParameterizedTest
  @CsvSource({"1.8", "17", "21"})
  void refusesAnOldJavaAndExplainsWhy(String specVersion) {
    boolean launched = Launcher.launch(specVersion, err, () -> started.set(true));

    assertThat(launched).isFalse();
    assertThat(started).isFalse();
    assertThat(errBytes.toString(StandardCharsets.UTF_8))
        .contains("GQS demande Java 25")
        .doesNotContain("UnsupportedClassVersionError");
  }

  @ParameterizedTest
  @CsvSource({"25", "26", "29"})
  void startsWithJava25OrNewer(String specVersion) {
    boolean launched = Launcher.launch(specVersion, err, () -> started.set(true));

    assertThat(launched).isTrue();
    assertThat(started).isTrue();
    assertThat(errBytes.size()).isZero();
  }

  @Test
  void startsWhenTheVersionCannotBeRead() {
    assertThat(Launcher.launch(null, err, () -> started.set(true))).isTrue();
    assertThat(started).isTrue();
  }
}
