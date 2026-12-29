# W2b : le jeton local de l'API web

Date : 28/12/2026. Deuxième des cinq parties de W2 (décisions D58 et D59), idée I26.

## Objectif
Qu'un conteneur Docker ordinaire ne puisse plus appeler l'API : il joint le port par `host.docker.internal` et peut
falsifier `Host` (constaté en W1b).

## Ce qui a été fait
- `ApiToken` (`gqs-adapters`) : lit `~/.gqs/api.token`, ou le crée avec 32 octets aléatoires. Vide ou abîmé, il empêche le
  démarrage et n'est pas remplacé.
- `TokenRequired` (`gqs-web`) : exige le jeton à toutes les adresses, Swagger compris, après `Host` et `Origin` et avant
  de lire le corps. `Bearer` pour un programme, `Basic` pour un navigateur.
- `RefusalWriter` : l'écriture d'un refus, partagée avec `LocalRequestsOnly`.
- Nouveau code d'erreur `TOKEN_REQUIRED` (401).
- Le message de Tomcat sur les en-têtes mal formés est coupé : il recopiait l'en-tête, jeton compris, dans le journal.

`gqs-web` ne lance toujours aucune analyse et ne voit pas le jeton Sonar.

## Vérifications
- Tests de la vraie API : jeton absent, faux, bon, sous les deux formes ; dans l'adresse ; Swagger ; `Host` et `Origin`
  refusés même avec le bon jeton ; rien n'est ajouté ni supprimé sans lui.
- Journal : le test échoue sans la coupure du message de Tomcat, et passe avec.
- Vrai jar, sur un dossier personnel à part : 401 sans jeton ou avec un faux, 200 avec le bon. Depuis un conteneur
  `alpine` ordinaire qui falsifie `Host` : 401 sans jeton ou avec un faux ; témoin : 200 avec le bon.
- Swagger dans Chrome, piloté par un script : le mot de passe est demandé une fois, la page s'affiche et un appel lancé
  depuis elle répond 200.
- Droits du fichier : `rw-------` dans un conteneur Linux ; sous Windows, seuls le compte, le système et les
  administrateurs (`icacls`).
- Relecture `gqs-reviewer` : ni contournement ni fuite ; repris : le journal du démarrage testé, le niveau `trace` de
  Tomcat, un fichier qui n'est pas de l'UTF-8, la documentation.
- `mvnw verify` complet sous Windows, avec `-T 2 -DforkCount=2` : 767 tests, 6 sautés, aucun échec, en 3 min 31.

## Limites
- Un programme lancé sous le même compte peut lire le jeton. Un conteneur à qui on donne le dossier personnel ou l'accès
  à Docker aussi.
- Un conteneur ordinaire joint toujours le port : il reçoit 401, mais peut occuper les connexions de l'API.
- Le jeton n'expire pas ; pour en changer, supprimer le fichier et relancer l'API.
- Sous Windows, GQS ne règle pas les droits du fichier : ils viennent du dossier personnel.
