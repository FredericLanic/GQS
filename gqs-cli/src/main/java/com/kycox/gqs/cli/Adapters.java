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
package com.kycox.gqs.cli;

import com.kycox.gqs.core.BuildRecipe;
import com.kycox.gqs.core.CodeAnalyser;
import com.kycox.gqs.core.ProjectDetector;
import com.kycox.gqs.core.ProjectQueue;
import com.kycox.gqs.core.Sandbox;
import com.kycox.gqs.core.SourceRepository;
import com.kycox.gqs.core.StepJournal;
import com.kycox.gqs.core.analysis.SecurityScanners;
import com.kycox.gqs.core.analysis.WatchPauses;
import java.util.function.Function;

/**
 * Tout ce que la commande {@code gqs} branche sur le monde extérieur, choisi à un seul endroit.
 *
 * @param steps     où noter les étapes d'une demande de la file
 * @param leftovers supprime ce que les analyses précédentes ont laissé ; à lancer sous le verrou
 * @param pauses    les attentes de {@code gqs process --watch}
 * @param accounts  la création des comptes du site
 */
record Adapters(SourceRepository source, ProjectDetector detector, Sandbox sandbox, BuildRecipe recipe,
    CodeAnalyser analyser, SecurityScanners scanners, WorkingDirectories directories,
    Function<Runnable, Interruption> interruptions, ProjectQueue queue, StepJournal steps, AnalysisLock lock,
    Runnable leftovers, WatchPauses pauses, Accounts accounts) {
}
