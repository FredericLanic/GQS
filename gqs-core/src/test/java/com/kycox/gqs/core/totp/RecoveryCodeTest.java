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
package com.kycox.gqs.core.totp;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import java.util.List;
import org.junit.jupiter.api.Test;

class RecoveryCodeTest {

  @Test
  void isShownInFourGroups() {
    assertThat(parsed("ABCDEFGH234567AB").display()).isEqualTo("ABCD-EFGH-2345-67AB");
  }

  @Test
  void isReadWithOrWithoutDashesSpacesAndCapitals() {
    assertThat(parsed(" abcd-efgh 2345-67ab ").display()).isEqualTo("ABCD-EFGH-2345-67AB");
  }

  @Test
  void refusesWhatIsNotARecoveryCode() {
    assertThat(List.of("", "ABCDEFGH234567A", "ABCDEFGH234567ABC", "ABCDEFGH234567A1", "123456"))
        .allSatisfy(typed -> assertThat(RecoveryCode.parse(typed)).isEmpty());
  }

  @Test
  void isKeptAsItsSha256() {
    // Calculé à part : printf AAAAAAAAAAAAAAAA | sha256sum
    assertThat(parsed("AAAA-AAAA-AAAA-AAAA").hash())
        .isEqualTo("991204fba2b6216d476282d375ab88d20e6108d109aecded97ef424ddd114706");
  }

  @Test
  void drawsADifferentCodeEachTime() {
    SecureRandom random = new SecureRandom();
    RecoveryCode first = RecoveryCode.random(random);

    assertThat(first.display()).matches("([A-Z2-7]{4}-){3}[A-Z2-7]{4}")
        .isNotEqualTo(RecoveryCode.random(random).display())
        .isNotEqualTo("AAAA-AAAA-AAAA-AAAA");
  }

  @Test
  void isNeverShownByAccident() {
    assertThat(parsed("ABCDEFGH234567AB")).hasToString("********");
  }

  private static RecoveryCode parsed(String typed) {
    return RecoveryCode.parse(typed).orElseThrow();
  }
}
