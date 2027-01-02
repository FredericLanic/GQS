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

import com.kycox.gqs.core.BuildOutputs;
import com.kycox.gqs.core.CodeFindings;
import com.kycox.gqs.core.CodeSecurityScanner;
import com.kycox.gqs.core.LibraryFindings;
import com.kycox.gqs.core.LibraryScanner;
import com.kycox.gqs.core.SecretFindings;
import com.kycox.gqs.core.SecretScanner;
import com.kycox.gqs.core.analysis.SecurityScanners;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class InterruptibleScannersTest {

  private final List<String> calls = new ArrayList<>();
  private final SecurityScanners scanners =
      InterruptibleScanners.of(new SecurityScanners(new Secrets(), new Libraries(), new Code()));

  @Test
  void stopsEachScannerOnceItsSearchIsOver() {
    scanners.secrets().scan(Path.of("."));
    scanners.libraries().scan(Path.of("."));
    scanners.code().scan(null);

    assertThat(calls).containsExactly("secrets", "fin secrets", "bibliothèques", "fin bibliothèques", "code",
        "fin code");
  }

  @Test
  void passesACancellationOn() {
    scanners.secrets().cancel();
    scanners.libraries().cancel();
    scanners.code().cancel();

    assertThat(calls).containsExactly("fin secrets", "fin bibliothèques", "fin code");
  }

  private final class Secrets implements SecretScanner {

    @Override
    public SecretFindings scan(Path sources) {
      calls.add("secrets");
      return SecretFindings.none(1);
    }

    @Override
    public void cancel() {
      calls.add("fin secrets");
    }
  }

  private final class Libraries implements LibraryScanner {

    @Override
    public LibraryFindings scan(Path sources) {
      calls.add("bibliothèques");
      return LibraryFindings.none(1);
    }

    @Override
    public void cancel() {
      calls.add("fin bibliothèques");
    }
  }

  private final class Code implements CodeSecurityScanner {

    @Override
    public CodeFindings scan(BuildOutputs outputs) {
      calls.add("code");
      return CodeFindings.none(1);
    }

    @Override
    public void cancel() {
      calls.add("fin code");
    }
  }
}
