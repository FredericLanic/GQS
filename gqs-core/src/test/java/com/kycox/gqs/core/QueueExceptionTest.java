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

import java.io.IOException;
import org.junit.jupiter.api.Test;

class QueueExceptionTest {

  @Test
  void keepsItsMessageAndItsCause() {
    IOException cause = new IOException("disque plein");

    QueueException failure = new QueueException("File illisible", cause);

    assertThat(failure).hasMessage("File illisible").hasCause(cause);
  }

  @Test
  void saysHowManyRequestsAreAlreadyWaiting() {
    assertThat(new QueueFullException(100)).hasMessageContaining("100 demandes en attente");
  }

  @Test
  void tellsAnUnreadableRequestFromAnUnreachableQueue() {
    assertThat(new UnreadableRequestException("illisible", null))
        .isInstanceOf(QueueException.class).hasMessage("illisible");
  }
}
