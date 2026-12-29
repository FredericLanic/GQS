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
package com.kycox.gqs.adapters.docker;

import com.kycox.gqs.adapters.home.GqsHome;
import com.kycox.gqs.adapters.home.HomeIdentifier;
import com.kycox.gqs.adapters.program.Runner;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Le créateur d'un objet Docker, écrit sur ses étiquettes : le programme, et le dossier de GQS qu'il utilise. Un numéro
 * de programme n'a de sens que sur le système qui l'a donné : un GQS lancé dans WSL partage le Docker de Windows, mais
 * pas son dossier.
 *
 * @param home l'identifiant du dossier ; vide s'il est illisible : l'objet ne sera alors jamais supprimé par le ménage
 */
record Owner(Runner program, Optional<String> home) {

  static final String HOME_LABEL = "com.kycox.gqs.home";
  static final String PID_LABEL = "com.kycox.gqs.pid";
  static final String STARTED_LABEL = "com.kycox.gqs.started";

  static Owner current() {
    return new Owner(Runner.current(), HomeIdentifier.readOrCreate(GqsHome.identifierFile()));
  }

  /** Les options à donner à {@code docker} quand il crée un objet. */
  List<String> labels() {
    List<String> labels = new ArrayList<>();
    home.ifPresent(identifier -> labels.addAll(label(HOME_LABEL, identifier)));
    labels.addAll(label(PID_LABEL, String.valueOf(program.pid())));
    labels.addAll(label(STARTED_LABEL, program.startedAt().toString()));
    return labels;
  }

  private static List<String> label(String name, String value) {
    return List.of("--label", name + "=" + value);
  }
}
