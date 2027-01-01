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
package com.kycox.gqs.core.login;

import com.kycox.gqs.core.Username;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

/**
 * La limite d'essais. Un essai est compté avant d'être vérifié : des essais envoyés en même temps ne passent pas tous.
 * Un nom inconnu est compté comme un autre.
 *
 * <p>Le mot de passe est compté par nom et au total. Le second facteur a son propre compteur, que seul quelqu'un qui a
 * le mot de passe peut faire monter. Un programme qui insiste sur un nom peut en retarder le titulaire au mot de passe.
 *
 * <p>Les inscriptions ont un compteur commun à tous, à part : elles ne retardent aucune connexion, mais un programme qui
 * s'inscrit sans cesse retarde les vrais nouveaux.
 */
public final class LoginThrottle {

  /** Les clés par nom ont un préfixe : aucune ne peut valoir « * ». */
  private static final String EVERYONE = "*";
  private static final String PASSWORD = "password:";
  private static final String SECOND_FACTOR = "second:";
  private static final String SIGN_UP = "signup:*";
  private static final AttemptPolicy PER_ACCOUNT =
      new AttemptPolicy(5, Duration.ofMinutes(15), Duration.ofDays(1));
  /** Attente courte : un programme qui insiste ne doit pas fermer la porte à tout le monde pour longtemps. */
  private static final AttemptPolicy OVERALL =
      new AttemptPolicy(30, Duration.ofMinutes(1), Duration.ofMinutes(15));

  /** Borne les comptes créés en masse, qui contourneraient le quota de chacun (D82). */
  private static final AttemptPolicy SIGN_UPS =
      new AttemptPolicy(5, Duration.ofHours(1), Duration.ofDays(1));

  private final AttemptStore store;
  private final Clock clock;

  public LoginThrottle(AttemptStore store, Clock clock) {
    this.store = store;
    this.clock = clock;
  }

  /** Remet tous les compteurs à zéro : seule la ligne de commande, sur ce poste, le propose. */
  public void forgetAll() {
    store.forgetAll();
  }

  /** Compte un essai de mot de passe au total. S'il est refusé, rend l'instant où réessayer. */
  Optional<Instant> countOverall() {
    Optional<Instant> delayed = count(EVERYONE, OVERALL);
    if (delayed.isEmpty()) {
      // Le ménage suit un essai admis : des noms inventés ne remplissent pas la base sans fin.
      store.forgetOlderThan(clock.instant().minus(PER_ACCOUNT.forgetAfter()));
    }
    return delayed;
  }

  /** Compte un essai de mot de passe sur ce nom. S'il est refusé, rend l'instant où réessayer. */
  Optional<Instant> countPassword(Username username) {
    return count(key(PASSWORD, username), PER_ACCOUNT);
  }

  /** Compte un essai de code sur ce compte. S'il est refusé, rend l'instant où réessayer. */
  Optional<Instant> countSecondFactor(Username username) {
    return count(key(SECOND_FACTOR, username), PER_ACCOUNT);
  }

  /** Compte une inscription, tous noms confondus. Si elle est refusée, rend l'instant où réessayer. */
  Optional<Instant> countSignUp() {
    return count(SIGN_UP, SIGN_UPS);
  }

  /** Après les deux facteurs seulement : connaître le mot de passe ne suffit pas à repartir de zéro. */
  void forget(Username username) {
    store.forget(key(PASSWORD, username));
    store.forget(key(SECOND_FACTOR, username));
  }

  private Optional<Instant> count(String key, AttemptPolicy policy) {
    Instant now = clock.instant();
    return store.update(key, before -> policy.after(before.orElse(Attempts.NONE), now))
        .filter(before -> before.blockedAt(now))
        .map(Attempts::blockedUntil);
  }

  /** Une empreinte du nom : un mot de passe tapé dans le champ du nom n'est pas écrit en clair dans la base. */
  static String key(String kind, Username username) {
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256")
          .digest(username.value().getBytes(StandardCharsets.UTF_8));
      return kind + HexFormat.of().formatHex(digest);
    } catch (NoSuchAlgorithmException missing) {
      throw new IllegalStateException("SHA-256 indisponible", missing);
    }
  }
}
