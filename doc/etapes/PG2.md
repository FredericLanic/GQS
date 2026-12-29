# PG2 : PostgreSQL remplace SQLite

Date : 29/12/2026. Seconde des deux PR du passage à PostgreSQL (décision D68).

## Objectif
Ranger la file d'attente dans la base PostgreSQL de GQS (PG1), avant d'y ajouter les comptes (W4).

## Ce qui a été fait
- `PostgresProjectQueue` remplace `SqliteProjectQueue` : mêmes ports du cœur, mêmes messages, même comportement.
- **Écritures** : chaque transaction commence par un verrou commun (`pg_advisory_xact_lock`), attendu 10 secondes au plus.
  C'est ce que faisait le verrou d'écriture de SQLite : limite de 100 demandes, doublons, suppression sans croiser la
  prise. Les lectures ne prennent pas ce verrou.
- **Schéma** : une seule migration Flyway, au format PostgreSQL. Les dates et le rapport restent du texte, vérifié à la
  lecture.
- **Mot de passe** : `start-database` le recopie à chaque démarrage dans `~/.gqs/database.password`. GQS le lit à chaque
  connexion ; il n'est ni dans l'adresse, ni dans un message.
- Un caractère nul est retiré d'une raison d'échec : PostgreSQL le refuse, et la demande aurait été reprise sans fin.
- SQLite est retiré (dépendance, code natif, `Enable-Native-Access`).
- **Base vide** (choix de Frédéric) : les demandes de `~/.gqs/queue.db` ne sont pas reprises ; GQS ne lit ni ne touche ce
  fichier.
- **Tests** : un vrai PostgreSQL 18, vidé avant chaque essai (`TestDatabase`). Les propriétés Java `gqs.db.port` et
  `gqs.db.name` y dirigent l'API web pendant ses essais.

## Vérifications
- Build complet (`mvnw clean verify`, 29/12/2026, Windows) : réussi, 976 tests, 0 échec, 6 sautés ; seuils de couverture
  atteints.
- Relecture `gqs-reviewer` : ses remarques sont reprises.
- Vrais jars `gqs.jar` et `gqs-web.jar`, sur une base PostgreSQL jetable et un dossier personnel à part : ajout et doublon,
  liste par l'API, page des demandes (réponse 200), ajout puis suppression, demande gardée après un redémarrage de la base,
  base arrêtée (503 pour l'API, message clair et code 1 pour `gqs add`).
- Essai réel après la fusion (29/12/2026) : `ladybug` ajouté à la file puis analysé avec Docker et Sonar. Demande
  terminée en environ 7 min 30, verdict « publiable avec avertissements » (commit `44e07f1`), gardé dans la base.

## Suite : des essais sans Docker (D69)
Après PG2, `gqs analyse` sur GQS échouait : les essais de la file lançaient un conteneur, ce que le bac à sable ne permet
pas. Testcontainers est remplacé par un PostgreSQL embarqué (`io.zonky.test`, 18.7.0).

- Build complet (`mvnw clean verify`, 29/12/2026, Windows, 10 min 30) : réussi, 976 tests, 0 échec, 6 sautés ; aucun
  `postgres.exe` resté.
- `gqs analyse` sur `develop`, après la fusion (30/12/2026, commit `78e75c0`) : build et tests réussis dans le bac à
  sable, barrière « GQS » réussie, couverture 97,3 %, aucun secret ni faille haute ou critique. Verdict « publiable avec
  avertissements » : un point SpotBugs de priorité moyenne (`COMMAND_INJECTION`, `ProcessDockerCli`), relu ensuite : faux
  positif (D70).
- Fusionnés : les essais sans Docker (PR 78), puis la correction de `--ref` que cette analyse avait révélée (PR 79, voir
  `G4.md`).

## Limites
- `gqs add`, `gqs process` et l'API ne marchent plus sans la base, donc sans Docker. `gqs analyse` s'en passe.
- **Une seule machine** : « en cours » se juge sur les programmes de ce poste, et le verrou d'analyse est un fichier. La
  base ne doit pas être partagée entre deux machines ni deux dossiers `~/.gqs`.
- Le compte `gqs` est administrateur de la base.
- Les essais de la base sont environ 1,5 à 2,5 fois plus lents qu'avec Docker sur le poste de Frédéric (D69).
- Un build coupé peut laisser des `postgres.exe` actifs, qui bloquent `mvn clean` (voir `README.md`).
- Si Docker s'arrête pendant une analyse, la base s'arrête aussi : le résultat n'est pas noté et l'analyse sera refaite.
