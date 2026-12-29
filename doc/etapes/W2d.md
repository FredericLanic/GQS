# W2d : rendre une demande après une panne

Date : 29/12/2026. Quatrième des cinq parties de W2 (décisions D58 et D61).

## Objectif
Une demande est dite « en cours » tant que le programme qui l'a prise tourne (D54). Le worker de W2e continuera de tourner
après une panne : sans cette étape, sa demande resterait « en cours » et l'API refuserait de la supprimer.

## Ce qui a été fait
- `ProjectQueue.release` : efface l'heure de la prise et le programme. L'essai reste compté.
- `SqliteProjectQueue` : ne rend qu'une demande sans résultat et prise par ce programme. Schéma inchangé.
- `ProcessCommand` : rend la demande quand l'analyse finit sans résultat (panne ou Ctrl+C). Si la file est inaccessible,
  un message le dit et la panne d'origine reste affichée.

`gqs process` s'arrête toujours à la première panne : continuer après elle, c'est W2e.

## Vérifications
- Build complet (`mvnw verify`, 29/12/2026) : réussi, 819 tests, 0 échec, 6 sautés ; seuils de couverture atteints.
- Tests de la file : demande rendue puis supprimable, ordre de passage gardé, demande d'un autre programme, terminée ou
  inconnue laissée telle quelle.
- Tests de `gqs process` : demande rendue après une panne et après une interruption, panne affichée même si la file est
  inaccessible.
- Pas essayé : une vraie panne de Docker ou de Sonar pendant une vraie analyse.

## Limites
- Un arrêt brutal ne rend rien : la demande redevient « en attente » parce que son programme est fini (D54).
- Après un Ctrl+C, le programme peut s'arrêter avant d'avoir rendu la demande : même effet.
