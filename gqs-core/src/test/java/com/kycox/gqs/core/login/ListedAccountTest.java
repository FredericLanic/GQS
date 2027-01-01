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

import com.kycox.gqs.core.AccountRole;
import com.kycox.gqs.core.Username;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class ListedAccountTest {

  /** La page des comptes reçoit ce record : y ajouter une empreinte ou un secret doit se voir. */
  @Test
  void carriesNoHashAndNoSecret() {
    ListedAccount account = new ListedAccount(7, new Username("alice"), AccountRole.USER,
        Instant.parse("2027-01-01T10:00:00Z"), true, false);

    assertThat(account.activated()).isTrue();
    assertThat(Arrays.stream(ListedAccount.class.getRecordComponents()).map(RecordComponent::getName))
        .containsExactly("id", "username", "role", "createdAt", "activated", "disabled");
  }
}
