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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class CommitShaTest {

  private static final String SHA = "b9f40e4b637c21843db7714c10d32a7980e495c2";

  @Test
  void keepsAFullSha() {
    assertThat(new CommitSha(SHA).value()).isEqualTo(SHA);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {"b9f40e4", "B9F40E4B637C21843DB7714C10D32A7980E495C2", "g9f40e4b637c21843db7714c10d32a7980e495c2"})
  void refusesAnythingButFortyLowercaseHexadecimals(String text) {
    assertThatThrownBy(() -> new CommitSha(text)).isInstanceOf(IllegalArgumentException.class);
  }
}
