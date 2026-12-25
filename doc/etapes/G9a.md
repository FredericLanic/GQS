# G9a : la file d'attente, l'ajout

Date : 25/12/2026. Première des trois parties de G9 (décision D46).

## Objectif
Mettre des dépôts en attente, pour les juger plus tard un par un.

## Ce qui a été fait
- `gqs-core` : le port `ProjectQueue`, son résultat `QueueAddition` et l'erreur `QueueException`.
- `gqs-adapters` : `SqliteProjectQueue`, avec le schéma `V1__file_attente.sql` appliqué par Flyway.
- `gqs-cli` : la commande `gqs ajoute <url> [--ref=<ref>]`. `RepositoryArguments` porte l'adresse et la référence,
  communes avec `gqs analyse`.
- Nouvelles dépendances : `sqlite-jdbc` et `flyway-core`.
- SQLite extrait son code natif dans `~/.gqs`, pas dans le dossier temporaire du système.

## Vérifications
- Tests de la file (doublon, casse, référence, demande déjà traitée, base illisible) et de la commande.
- Essai du vrai jar avec un dossier personnel jetable : ajout, doublon, `--ref`, et trois séries de 8 ajouts
  simultanés sur une base neuve (24 réussites, aucun doublon).
- Un test automatique lance 8 ajouts en même temps sur une base neuve ; répété 15 fois sans échec.
- Jar lancé quatre fois de suite : un seul fichier natif de SQLite reste dans `~/.gqs`.
- Relecture `gqs-reviewer`, corrigé : test manquant dans le cœur, dossier du code natif, message d'erreur qui dit quoi
  faire, commentaire inexact sur la relecture de l'adresse, règle d'architecture pour le paquet `queue`.
- `mvnw verify` complet : 567 tests, 5 sautés, aucun échec.
- Deux défauts trouvés et corrigés : Flyway gardait ouvert un fichier qui n'est pas une base (Windows refusait alors
  de le supprimer) ; Java 25 affichait un avertissement au chargement de SQLite.

## Limites
- Rien ne traite encore la file (G9b), et aucune commande ne l'affiche.
- L'existence du dépôt et de la référence n'est vérifiée qu'au traitement.
- La file n'a pas de taille maximale.
- G9b devra repasser les lignes lues par `RepositoryUrl.parse` avant de cloner : le fichier a pu être modifié.
- `GqsCommand.commandLine` a 9 paramètres : à regrouper avec le remaniement de G9b.
