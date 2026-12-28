# W2a : le nombre d'objets Git d'un clone

Date : 28/12/2026. Première des cinq parties de W2 (décisions D57 et D58), idée I23.

## Objectif
Qu'un dépôt fait de millions de très petits objets n'épuise pas la mémoire de GQS : le worker de W2 tournera sans personne
pour le relancer.

## Ce qui a été fait
- `CloneLimits` : une limite de plus, 5 millions d'objets Git, historique compris.
- `DownloadMonitor` : lit le nombre que JGit annonce avant le premier objet, et annule le clone juste après s'il est
  trop grand. Les paquets d'un même clone s'additionnent.
- Rien ne change dans `gqs process` : `RepositoryTooLargeException` est déjà notée en échec, et la file continue.

## Vérifications
- Essai de JGit seul, avec un vrai serveur Git local : 1 million d'objets se clonent avec 128 Mo de mémoire, et le
  nombre est annoncé avant la lecture. Avec 3 millions, l'annonce est la même ; ces clones ont été coupés avant la fin.
- Tests : un objet de trop, juste à la limite, plusieurs paquets, comptes du serveur ignorés, vrai clone arrêté.
- Relecture `gqs-reviewer` : rien de bloquant ; repris : l'addition des paquets, un test plus strict, la documentation.
- `mvnw verify` complet sous Windows : 739 tests, 5 sautés, aucun échec, en 5 min 17.

## Limites
- Les 350 Mo pour 5 millions d'objets sont estimés à partir de l'essai à 1 million, pas mesurés. Un dépôt plein de
  différences (« deltas ») pourrait en demander plus : non essayé.
- JGit réserve une case par objet annoncé avant que GQS puisse refuser : environ 200 Mo pour 50 millions (calculé).
- Le seuil est fixe : avec un Java limité à moins de 512 Mo, il serait trop haut.
