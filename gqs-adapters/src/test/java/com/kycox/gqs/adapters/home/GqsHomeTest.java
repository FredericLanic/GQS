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
package com.kycox.gqs.adapters.home;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class GqsHomeTest {

  @Test
  void keepsTheQueueAndTheApiTokenInTheGqsDirectoryOfTheUser() {
    Path home = Path.of(System.getProperty("user.home"), ".gqs");

    assertThat(GqsHome.directory()).isEqualTo(home);
    assertThat(GqsHome.databasePasswordFile()).isEqualTo(home.resolve("database.password"));
    assertThat(GqsHome.apiTokenFile()).isEqualTo(home.resolve("api.token"));
    assertThat(GqsHome.totpKeyFile()).isEqualTo(home.resolve("totp.key"));
    assertThat(GqsHome.identifierFile()).isEqualTo(home.resolve("home.id"));
  }
}
