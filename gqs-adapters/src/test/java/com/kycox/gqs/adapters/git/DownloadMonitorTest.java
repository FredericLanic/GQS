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
package com.kycox.gqs.adapters.git;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kycox.gqs.core.RepositoryTooLargeException;
import com.kycox.gqs.core.RepositoryUrl;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DownloadMonitorTest {

  private static final RepositoryUrl URL = new RepositoryUrl("owner", "repo");

  @TempDir
  private Path objects;

  @Test
  void letsTheDownloadStartBeforeTheFolderExists() {
    DownloadMonitor monitor = new DownloadMonitor(minutes(1), objects.resolve("later"), 10, Duration.ZERO);

    assertThat(monitor.isCancelled()).isFalse();
    assertThatCode(() -> monitor.ensureFinalSizeAccepted(URL)).doesNotThrowAnyException();
  }

  @Test
  void stopsTheDownloadAndRemembersWhyOnceTheFolderIsGone() throws IOException {
    Path pack = Files.write(Files.createDirectory(objects.resolve("pack")).resolve("incoming.pack"), new byte[11]);
    DownloadMonitor monitor = new DownloadMonitor(minutes(1), objects, 10, Duration.ZERO);

    assertThat(monitor.isCancelled()).isTrue();
    Files.delete(pack);

    IOException cause = new IOException("Download cancelled");
    assertThatThrownBy(() -> monitor.ensureNotTooLarge(URL, cause))
        .isInstanceOf(RepositoryTooLargeException.class).hasCause(cause);
  }

  @Test
  void acceptsExactlyTheMaximumSize() throws IOException {
    Files.write(objects.resolve("incoming.pack"), new byte[10]);

    assertThat(new DownloadMonitor(minutes(1), objects, 10, Duration.ZERO).isCancelled()).isFalse();
  }

  @Test
  void stopsWhenTheTimeIsOver() {
    DownloadMonitor monitor = new DownloadMonitor(minutes(0), objects, 10, Duration.ZERO);

    assertThat(monitor.isCancelled()).isTrue();
    assertThatCode(() -> monitor.ensureNotTooLarge(URL, null)).doesNotThrowAnyException();
  }

  private static Deadline minutes(int minutes) {
    return new Deadline(Duration.ofMinutes(minutes));
  }
}
