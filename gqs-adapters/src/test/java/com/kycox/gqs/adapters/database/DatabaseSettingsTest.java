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
package com.kycox.gqs.adapters.database;

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.adapters.home.GqsHome;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class DatabaseSettingsTest {

  @AfterEach
  void forgetsTheProperties() {
    System.clearProperty("gqs.db.port");
    System.clearProperty("gqs.db.name");
  }

  @Test
  void pointsToTheDatabaseOfThisComputer() {
    assertThat(DatabaseSettings.local()).isEqualTo(
        new DatabaseSettings("jdbc:postgresql://127.0.0.1:5433/gqs", "gqs", GqsHome.databasePasswordFile()));
  }

  @Test
  void letsATestPointToAnotherDatabase() {
    System.setProperty("gqs.db.port", "6000");
    System.setProperty("gqs.db.name", "essai");

    assertThat(DatabaseSettings.local().url()).isEqualTo("jdbc:postgresql://127.0.0.1:6000/essai");
  }
}
