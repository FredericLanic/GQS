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

/** Le dépôt dépasse une limite de taille de GQS : c'est lui qui est en cause, pas le réseau ni le poste. */
public final class RepositoryTooLargeException extends RepositoryFetchException {

  /** @param reason la limite dépassée, par exemple « plus de 1024 Mo à télécharger » */
  public RepositoryTooLargeException(RepositoryUrl url, String reason, Throwable cause) {
    super("Dépôt trop gros : " + url + " (" + reason + ")", cause);
  }
}
