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

import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

class RequesterTest {

  @Test
  void letsThisComputerSeeEveryRequestWithoutAnAccount() {
    Requester computer = new Requester.ThisComputer();

    assertThat(computer.account()).isEmpty();
    assertThat(computer.seesEveryRequest()).isTrue();
    assertThat(computer.quota()).isEmpty();
  }

  @Test
  void letsAnAdministratorSeeEveryRequestUnderItsAccount() {
    Requester administrator = new Requester.Administrator(3);

    assertThat(administrator.account()).isEqualTo(OptionalLong.of(3));
    assertThat(administrator.seesEveryRequest()).isTrue();
    assertThat(administrator.quota()).isEmpty();
  }

  @Test
  void limitsAMemberToItsAccount() {
    Requester member = new Requester.Member(4);

    assertThat(member.account()).isEqualTo(OptionalLong.of(4));
    assertThat(member.seesEveryRequest()).isFalse();
    assertThat(member.quota()).contains(new RequestQuota(3, 10));
  }
}
