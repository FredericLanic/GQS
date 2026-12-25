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

import java.util.List;
import java.util.stream.Stream;

/**
 * Le verdict et les contrôles qui l'expliquent. Le verdict se déduit des contrôles : il ne peut pas les contredire.
 *
 * @param checks tous les contrôles, réussis ou non
 */
public record Judgement(List<CheckResult> checks) {

  public Judgement {
    checks = List.copyOf(checks);
  }

  /**
   * La conclusion. Un seul échec refuse tout le dépôt : une couverture globale élevée ne doit pas cacher
   * une techno mal testée. Sans aucun contrôle on ne peut rien affirmer : incertain. Un avertissement ne compte
   * qu'en dernier : il ne cache jamais un échec ni une mesure manquante.
   */
  public Verdict verdict() {
    if (hasStatus(CheckStatus.FAILED)) {
      return Verdict.REJECTED;
    }
    if (checks.isEmpty() || hasStatus(CheckStatus.NOT_EVALUATED)) {
      return Verdict.UNCERTAIN;
    }
    return hasStatus(CheckStatus.WARNING) ? Verdict.PUBLISHABLE_WITH_WARNINGS : Verdict.PUBLISHABLE;
  }

  /** Les contrôles réussis qui demandent pourtant une relecture. */
  public List<CheckResult> warnings() {
    return ofStatus(CheckStatus.WARNING).toList();
  }

  /** Les contrôles qui empêchent de publier : les échecs d'abord, puis les non évalués. */
  public List<CheckResult> reasons() {
    return Stream.concat(ofStatus(CheckStatus.FAILED), ofStatus(CheckStatus.NOT_EVALUATED)).toList();
  }

  /** Le code de sortie de la commande. */
  public int exitCode() {
    return verdict().exitCode();
  }

  private boolean hasStatus(CheckStatus status) {
    return ofStatus(status).findAny().isPresent();
  }

  private Stream<CheckResult> ofStatus(CheckStatus status) {
    return checks.stream().filter(check -> check.status() == status);
  }
}
