# W1a : suivre une demande de la file

Date : 26/12/2026. Première moitié de W1 (décision D51) ; l'API web vient en W1b.

## Objectif
Retrouver une demande par son numéro, jusqu'à son verdict, sans gêner `gqs process`.

## Ce qui a été fait
- Port `RequestLookup` et types `TrackedRequest`, `RequestState` (`gqs-core`).
- `SqliteProjectQueue` lit sans prendre le droit d'écrire, et revérifie chaque demande lue.
- Nombre maximal de demandes en attente (`QueueFullException`), pour la future API ; la ligne de commande n'en a pas.
- `GqsHome` dit où est `~/.gqs`, pour la ligne de commande et, plus tard, le web.
- Aucun changement visible pour `gqs` : le `README.md` ne change pas.

## Vérifications
- Tests : lecture pendant qu'un autre écrit, deux programmes Java sur la même file, douze ajouts simultanés pour trois
  places, demande modifiée hors de GQS, fichier déplacé entre deux lectures.
- Relecture `gqs-reviewer`, corrigé : un test pouvait ne jamais finir ; une lecture restait en échec après le déplacement
  du fichier de la file.
- `mvnw verify` complet, avec `-DforkCount=2` : 645 tests, 5 sautés, aucun échec, en 4 min 17. Pas encore lancé sous
  Linux : la CI le fera sur la PR.

## Limites
- Une demande en cours d'analyse se lit « en attente ».
- Rien ne lit encore la file : l'API vient en W1b, l'affichage en ligne de commande est l'idée I24.
- La première lecture d'un programme, ou celle qui suit le déplacement du fichier, met le schéma à jour, et peut donc attendre qu'une écriture finisse.

Depuis D54 (27/12/2026), une demande en cours d'analyse se lit « en cours » : voir `W1b.md`.
