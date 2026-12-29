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

import com.kycox.gqs.adapters.home.ApiToken;
import com.kycox.gqs.adapters.home.GqsHome;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Le jeton local, créé au premier démarrage. Seul l'emplacement de son fichier est journalisé. */
@Configuration
class TokenConfiguration {

  private static final Logger LOG = LoggerFactory.getLogger(TokenConfiguration.class);

  @Bean
  ApiToken apiToken() {
    ApiToken token = ApiToken.readOrCreate(GqsHome.apiTokenFile());
    LOG.info("Jeton de l'API : à lire dans {}", GqsHome.apiTokenFile());
    return token;
  }
}
