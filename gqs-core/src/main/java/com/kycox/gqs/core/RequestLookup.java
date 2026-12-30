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
import java.util.Optional;

/**
 * Retrouve les demandes, pour les suivre jusqu'à leur résultat. Séparé de {@link ProjectQueue} : qui suit
 * une demande ne doit rien pouvoir y prendre ni y écrire.
 */
public interface RequestLookup {

  /**
   * La demande de ce numéro, vide s'il n'y en a pas. Lève une {@link QueueException} si la file ne peut pas être lue,
   * et une {@link UnreadableRequestException} si la demande, modifiée hors de GQS, est illisible.
   */
  Optional<TrackedRequest> find(long id);

  /**
   * Une page des demandes, la plus récente d'abord. Une demande illisible garde sa place. Lève une
   * {@link QueueException} si la file ne peut pas être lue.
   *
   * @param number le numéro de la page, à partir de 1
   * @param size   le nombre de demandes par page
   */
  RequestPage findPage(int number, int size);

  /**
   * Les étapes commencées de l'analyse, en cours ou terminée, dans l'ordre. Vide si la demande attend, ou si l'heure de
   * sa prise est inconnue. Une étape abîmée est ignorée. Lève une {@link QueueException} si la file ne peut pas être lue.
   */
  List<StepProgress> findSteps(long id);
}
