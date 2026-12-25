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

import org.junit.jupiter.api.Test;

/** Les fautes du dépôt disent lequel est en cause et pourquoi, sans perdre l'erreur d'origine. */
class RepositoryFaultTest {

  private static final RepositoryUrl URL = new RepositoryUrl("owner", "repo");
  private static final Exception CAUSE = new IllegalStateException("détail technique");

  @Test
  void aRepositoryThatIsTooLargeNamesTheLimit() {
    assertThat(new RepositoryTooLargeException(URL, "plus de 1024 Mo de fichiers", CAUSE))
        .hasMessage("Dépôt trop gros : owner/repo (plus de 1024 Mo de fichiers)").hasCause(CAUSE);
  }

  @Test
  void aRepositoryThatCannotBeExtractedDoesNotRepeatTheTechnicalDetail() {
    assertThat(new RepositoryExtractionException(URL, CAUSE))
        .hasMessageContaining("owner/repo").hasMessageNotContaining("détail technique").hasCause(CAUSE);
  }

  @Test
  void aRepositoryThatCannotBeJudgedKeepsItsCause() {
    assertThat(new RepositoryAnalysisException("Mesures inattendues", CAUSE))
        .hasMessage("Mesures inattendues").hasCause(CAUSE);
  }
}
