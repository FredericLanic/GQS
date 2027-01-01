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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class RequestQuotaTest {

  private final RequestQuota quota = new RequestQuota(3, 10);

  @Test
  void allowsOneMoreBelowBothLimits() {
    assertThatCode(() -> quota.ensureAllowsOneMore(2, 9)).doesNotThrowAnyException();
  }

  @Test
  void refusesOneMoreAtTheWaitingLimit() {
    assertThatThrownBy(() -> quota.ensureAllowsOneMore(3, 3))
        .isInstanceOf(QuotaExceededException.class).hasMessage(quota.rule());
  }

  @Test
  void saysTheRuleAndWhatToDo() {
    assertThat(quota.rule()).contains("3 demandes en attente", "10 ajoutées sur 24 heures", "réessayez plus tard");
  }

  @Test
  void refusesOneMoreAtTheDailyLimit() {
    assertThatThrownBy(() -> quota.ensureAllowsOneMore(0, 10))
        .isInstanceOf(QuotaExceededException.class).hasMessageContaining("10 ajoutées sur 24 heures");
  }
}
