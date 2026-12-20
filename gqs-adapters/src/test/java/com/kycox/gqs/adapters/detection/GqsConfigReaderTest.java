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
package com.kycox.gqs.adapters.detection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.core.InvalidProjectConfigurationException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GqsConfigReaderTest {

  @TempDir
  Path sources;

  @Test
  void asksNothingWithoutTheFile() {
    assertThat(read()).isEqualTo(GqsConfig.EMPTY);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "# rien\n", "{}"})
  void asksNothingFromAnEmptyFile(String content) throws IOException {
    write(content);

    assertThat(read()).isEqualTo(GqsConfig.EMPTY);
  }

  @Test
  void readsTheJavaAndTheProfiles() throws IOException {
    write("java: 17\nmaven:\n  profiles: [ci, fast]\n");

    GqsConfig config = read();

    assertThat(config.java()).hasValue(17);
    assertThat(config.mavenProfiles()).containsExactly("ci", "fast");
  }

  @ParameterizedTest
  @ValueSource(strings = {"java: 1.8", "java: '8'", "java: \"1.8\""})
  void readsAJavaWrittenAsAnOldVersion(String line) throws IOException {
    write(line);

    assertThat(read().java()).hasValue(8);
  }

  @Test
  void readsAFileWithoutJava() throws IOException {
    write("maven:\n  profiles: [ci]\n");

    assertThat(read().java()).isEmpty();
  }

  @Test
  void readsMavenWithoutProfiles() throws IOException {
    write("maven: {}\n");

    assertThat(read()).isEqualTo(GqsConfig.EMPTY);
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "port: 8080",
      "maven:\n  goals: [verify]",
      "java: [21]",
      "java: latest",
      "java: true",
      "maven: oui",
      "maven:\n  profiles: ci",
      "maven:\n  profiles: [1]",
      "- java",
      "java: 21\njava: 17",
      "java: &a 21\nmaven: *a",
      "java: [unclosed"})
  void refusesWhatItDoesNotUnderstand(String content) throws IOException {
    write(content);

    assertThatThrownBy(this::read)
        .isInstanceOf(InvalidProjectConfigurationException.class)
        .hasMessageStartingWith("gqs.yml : ");
  }

  @Test
  void refusesAFileThatIsNotText() throws IOException {
    Files.write(sources.resolve("gqs.yml"), new byte[] {(byte) 0xC3, 0x28});

    assertThatThrownBy(this::read).isInstanceOf(InvalidProjectConfigurationException.class);
  }

  @Test
  void doesNotCopyTheFileIntoItsMessages() throws IOException {
    write("mot_de_passe_secret: 1");

    assertThatThrownBy(this::read).message().doesNotContain("mot_de_passe_secret");
  }

  private GqsConfig read() {
    return new GqsConfigReader().read(new ProjectFiles(sources));
  }

  private void write(String content) throws IOException {
    Files.writeString(sources.resolve("gqs.yml"), content);
  }
}
