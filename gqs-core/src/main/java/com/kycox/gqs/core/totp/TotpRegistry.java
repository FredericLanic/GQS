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
package com.kycox.gqs.core.totp;

import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * Les TOTP et codes de secours des comptes. Chaque méthode qui écrit et rend un booléen le fait d'un seul tenant : deux
 * demandes simultanées ne peuvent pas réussir toutes les deux. Toutes lèvent une
 * {@link com.kycox.gqs.core.AccountException} si les comptes sont inaccessibles.
 */
public interface TotpRegistry {

  /** Enregistre un secret en attente, à la place du précédent. Faux si le compte a déjà un TOTP actif. */
  boolean savePending(long accountId, TotpSecret secret);

  Optional<StoredTotp> find(long accountId);

  /** Vrai si le compte a un TOTP actif. Le secret n'est pas lu : la réponse ne dépend pas de la clé de chiffrement. */
  boolean isActive(long accountId);

  /**
   * Active le secret en attente de cette version, note le pas qui l'a confirmé et enregistre les empreintes des codes de
   * secours. Faux si ce secret n'est plus en attente.
   */
  boolean activate(long accountId, long version, long step, List<String> recoveryCodeHashes);

  /**
   * Note le pas d'un code accepté du secret de cette version. Faux s'il n'est pas plus récent que le dernier (le code a
   * déjà servi), ou si le secret a changé depuis.
   */
  boolean acceptStep(long accountId, long version, long step);

  /**
   * Garde un nouveau secret à côté du TOTP actif, à la place du précédent. Rend sa version, jamais reprise par un autre
   * secret ; vide sans TOTP actif.
   */
  OptionalLong saveReplacement(long accountId, TotpSecret secret);

  /** Le secret qui attend de remplacer le TOTP actif. */
  Optional<StoredTotp> findReplacement(long accountId);

  /**
   * Met le secret en attente de cette version à la place de l'actif, note le pas qui l'a confirmé et ferme les sessions
   * du compte. Rend la nouvelle version des sessions ; vide si ce secret n'est plus en attente, ou si le compte est
   * désactivé ou n'en est plus à {@code expectedSessionVersion}.
   */
  OptionalLong replace(long accountId, long version, long step, long expectedSessionVersion);

  /**
   * Remplace tous les codes de secours d'un TOTP actif et ferme les sessions du compte. Rend la nouvelle version des
   * sessions ; vide sans TOTP actif, ou si le compte est désactivé ou n'en est plus à {@code expectedSessionVersion}.
   */
  OptionalLong replaceRecoveryCodes(long accountId, long expectedSessionVersion, List<String> recoveryCodeHashes);

  /** Consomme un code de secours d'un TOTP actif. Faux s'il est inconnu ou déjà utilisé. */
  boolean useRecoveryCode(long accountId, String codeHash);
}
