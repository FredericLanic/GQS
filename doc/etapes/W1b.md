# W1b : l'API web

Date : 26/12/2026. Deuxième moitié de W1 (décisions D51 et D52).

## Objectif
Envoyer un dépôt à GQS par HTTP et suivre sa demande jusqu'au verdict, sans ouvrir GQS au réseau.

## Ce qui a été fait
- Module `gqs-web` : Spring Boot 4.2.1, un jar lançable `gqs-web.jar`.
- `POST /api/analyses` et `GET /api/analyses/{id}`.
- Protections : écoute sur ce poste seulement, `Host` et `Origin` vérifiés, JSON seul, corps limité, messages fixes.
- `UnreadableRequestException` : une demande illisible se distingue d'une file inaccessible.
- `jackson-bom` est importé avant Spring Boot, sinon deux versions de Jackson se mélangent.

## Vérifications
- Tests de la vraie API, avec des requêtes écrites à la main : ajout, suivi, chaque code d'erreur, autre `Host`, autre
  `Origin`, corps trop grand annoncé ou en morceaux, jeton dans l'adresse ni renvoyé ni journalisé.
- Vrai jar, sur une file à part : démarrage, ajout et suivi ; refus de `0.0.0.0` ; `application.properties` du dossier
  courant ignoré ; SQLite et Flyway marchent dans le jar.
- Bac à sable (réseau fermé et proxy de GQS) : l'API n'est jointe ni directement ni par le proxy (403). Témoin : un
  conteneur ordinaire la joint.
- Relecture `gqs-reviewer`, points corrigés : couverture de la classe de démarrage, forme des réponses d'erreur échappées
  (`ErrorEndpoint`), tests manquants.
- `mvnw verify` complet, avec `-DforkCount=2` : 689 tests, 5 sautés, aucun échec, en 3 min 37. Sous Linux, les tests passent en CI.
- Sur la PR, SonarCloud a relevé `ErrorEndpoint`, qui acceptait toutes les méthodes sans les nommer (`java:S3752`) :
  corrigé par deux entrées, lectures et écritures à part.

## Limites
- Aucune analyse n'est lancée : il faut lancer `gqs process` (ou, depuis W2e, `gqs process --watch`).
- Sans comptes, tout programme du poste peut appeler l'API, y compris un conteneur Docker ordinaire avec réseau (constaté avec Docker Desktop).
- Une requête HTTP mal formée reçoit la page d'erreur HTML de Tomcat, sans détail.

## Ajout du 27/12/2026 : Swagger UI (D53)
Éteint par défaut ; `--spring.profiles.active=swagger` l'allume. Essayé avec le vrai jar, sur une file à part : la page
s'ouvre, un ajout envoyé depuis la page répond 201, et le navigateur ne contacte que l'API.
Relecture `gqs-reviewer`, points corrigés : un test qui ne vérifiait rien, le document d'exemple d'un autre site
coupé, l'affichage dans un cadre interdit, le `README.md`. `mvnw verify` complet sous Windows : 698 tests, 5 sautés,
aucun échec.

## Ajout du 27/12/2026 : demande « en cours » (D54)
Un essai de Frédéric : `WAITING` pendant que `gqs process` analysait. L'API dit maintenant `RUNNING`, avec `startedAt`.
Relecture `gqs-reviewer` : documentation précisée. `mvnw verify` complet sous Windows, sur une copie : 707 tests,
5 sautés, aucun échec. Pas essayé avec un vrai `gqs process` (le plantage l'est par un programme de test tué).

## Ajout du 27/12/2026 : supprimer une demande en attente (D55)
`DELETE /api/analyses/{id}` : 204 en attente (même abîmée), 409 en cours ou terminée, 404 inconnue.
Limite : un `gqs.jar` d'avant D54 ne note pas sa prise, sa demande en cours serait supprimable.
Relecture `gqs-reviewer` : rien de bloquant, remarques reprises. `mvnw verify` complet sous Windows, sur une copie : 722 tests,
5 sautés, aucun échec. Pas essayé avec les vrais jars.

Les trois ajouts sont fusionnés (PR 49, 50 et 51). Sur `develop` (`f999a15`), `mvnw verify` : 722 tests, 5 sautés,
aucun échec ; le `DELETE` n'est toujours pas essayé avec les vrais jars.

## Ajout du 27/12/2026 : lister les demandes (D56)
`GET /api/analyses?page=1&size=20` : page par page, sans les rapports ; une demande illisible a l'état `UNREADABLE`.
