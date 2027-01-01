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
package com.kycox.gqs.core.login;

import static org.assertj.core.api.Assertions.assertThat;

import com.kycox.gqs.core.login.AccountAdministration.Outcome;
import org.junit.jupiter.api.Test;

class AccountAdministrationTest {

  /** La page des comptes répond à chacune de ces issues : en ajouter une demande de choisir sa réponse. */
  @Test
  void endsInOneOfThreeWays() {
    assertThat(Outcome.values()).containsExactly(Outcome.DONE, Outcome.UNKNOWN, Outcome.LAST_ADMINISTRATOR);
  }
}
