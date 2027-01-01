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
package com.kycox.gqs.web;

import com.kycox.gqs.adapters.database.DatabaseSettings;
import com.kycox.gqs.adapters.queue.PostgresProjectQueue;
import com.kycox.gqs.core.Requester;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** La file d'attente, la même que celle de la ligne de commande. */
@Configuration
class QueueConfiguration {

  /** Au-delà, l'API refuse d'ajouter un dépôt. */
  private static final int MAXIMUM_WAITING = 100;

  @Bean
  PostgresProjectQueue queue() {
    return new PostgresProjectQueue(DatabaseSettings.local(), MAXIMUM_WAITING);
  }

  /** Le schéma est mis à jour au démarrage, et une file illisible se voit tout de suite. */
  @Bean
  ApplicationRunner queueCheck(PostgresProjectQueue queue) {
    return arguments -> queue.find(0, new Requester.ThisComputer());
  }
}
