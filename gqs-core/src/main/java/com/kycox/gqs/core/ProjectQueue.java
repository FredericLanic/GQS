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

import java.util.Optional;

/**
 * La file d'attente des dépôts à juger, traités plus tard un par un. Chaque méthode lève une {@link QueueException} si
 * la file ne peut pas être lue ou écrite.
 */
public interface ProjectQueue {

  /** Les prises au plus d'une demande : sans résultat après la dernière, elle est abandonnée (D81). */
  int MAXIMUM_ATTEMPTS = 5;

  /**
   * Met un dépôt en attente. Un même dépôt (sans tenir compte de la casse, comme GitHub) et une même référence déjà en
   * attente pour le même compte ne sont pas ajoutés deux fois ; deux comptes ont chacun leur
   * demande (D79). Une demande en cours de traitement attend encore. Une file qui limite le nombre
   * de demandes en attente lève une {@link QueueFullException} quand elle est pleine. Un
   * demandeur qui a atteint son {@link Requester#quota} reçoit une {@link QuotaExceededException}.
   */
  QueueAddition add(RepositoryUrl url, GitRef ref, Requester requester);

  boolean hasWaiting();

  /**
   * La prochaine demande : la moins souvent essayée, puis la plus ancienne. Elle reste en attente tant qu'aucun
   * résultat n'est enregistré : un arrêt ou une panne ne la perd pas, elle repasse seulement derrière les autres. Après
   * {@link #MAXIMUM_ATTEMPTS} prises sans résultat, elle n'est plus donnée et passe en échec. Elle est
   * dite en cours tant que le programme qui l'a prise tourne et ne l'a pas rendue ({@link #release}).
   */
  Optional<QueuedProject> takeNext();

  /**
   * Rend une demande prise par ce programme et restée sans résultat, après une panne ou une interruption : elle n'est
   * plus dite en cours, même si ce programme tourne encore. Son essai reste compté. Sans effet sur une demande terminée,
   * supprimée ou prise par un autre programme.
   */
  void release(long id);

  /**
   * Termine une demande par un verdict, quel qu'il soit.
   *
   * @param report le verdict détaillé, en JSON
   */
  void recordVerdict(long id, CommitSha commit, Verdict verdict, String report);

  /** Termine une demande dont le dépôt n'a pas pu être jugé, par sa faute et non par une panne de GQS. */
  void recordFailure(long id, String reason);
}
