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

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CreateAccountTest {

  @Test
  void registersTheHashAndNeverThePassword() {
    List<String> registered = new ArrayList<>();
    CreateAccount accounts = new CreateAccount(password -> "empreinte", (username, hash, role) -> {
      registered.add(username + " " + hash + " " + role);
      return 7;
    });

    long id = accounts.create(new Username("alice"), new Password("un mot de passe".toCharArray()), AccountRole.ADMIN);

    assertThat(id).isEqualTo(7);
    assertThat(registered).containsExactly("alice empreinte ADMIN");
  }
}
