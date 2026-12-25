# G9c : taille des clones, mesures impossibles, ménage de Sonar

Date : 25/12/2026. Dernière des trois parties de G9 (décision D48).

## Objectif
Qu'un dépôt fautif n'arrête plus la file à chaque passage, et que Sonar ne grossisse pas sans fin.

## Ce qui a été fait
- `CloneLimits` : 1 Go téléchargé, 1 Go de fichiers, 100 000 fichiers et dossiers, 10 minutes.
- `DownloadMonitor` : arrête JGit pendant le téléchargement. `CommitContent` : compte le commit avant de l'extraire.
- `RepositoryTooLargeException` et `RepositoryExtractionException` : fautes du dépôt, notées en échec par `gqs traite`.
- `SonarClient` : une mesure impossible, ou une réponse trop grande sur un projet, est une faute du dépôt ; la raison
  notée dit quelle mesure.
- `infra/sonar/menage-projets-gqs` (`.ps1` et `.sh`) : montre, puis supprime sur demande, les vieux projets de GQS.

## Vérifications
- Essai de JGit seul : un clone de 40 Mo limité à 10 Mo s'arrête à 10 Mo ; un dépôt de 22 Ko donne 200 Mo une fois extrait.
- Tests : dépôt trop gros à télécharger, trop gros une fois extrait, dossiers imbriqués qui décrivent dix milliards de
  fichiers, dépôt juste à la limite, sous-module, noms interdits ou trop longs, disque plein. Avant la correction, un nom interdit arrêtait la file.
- Script essayé sur un SonarQube 26.12 jetable, avec plus de 500 projets : les deux versions donnent la même liste et ne
  suppriment que les projets voulus, même avec un nom de projet piégé. Le compte `gqs-analyse` ne peut ni lister ni
  supprimer les projets, même ceux qu'il a créés.
- Un dépôt sans aucune ligne de code obtient une barrière « OK » de Sonar : il n'arrête pas la file.
- Relecture `gqs-reviewer`, corrigé : un nom trop long, ou un échec d'extraction, passait encore pour une panne ; un test ne
  prouvait pas l'arrêt du téléchargement ; le script revérifie lui-même la date avant de supprimer.
- `mvnw verify` complet : 621 tests, 5 sautés, aucun échec, en 3 min 40.

## Limites
- La taille reçue est contrôlée entre deux objets Git et toutes les 200 ms : elle peut être dépassée de la taille d'un objet,
  plus ce qui arrive entre deux contrôles.
- Un `.gitattributes` qui demande des fins de ligne Windows peut doubler la taille des fichiers extraits.
- Le nombre d'objets Git de l'historique n'est pas limité : des dizaines de millions de petits objets pourraient épuiser la
  mémoire de GQS (non essayé).
- Une erreur de Sonar (code 500, délai dépassé) qui ne toucherait qu'un projet reste une panne.
- Un clone de plus de 10 minutes reste une panne : un dépôt permis, mais trop long à cloner sur un réseau lent, arrête
  encore la file à chaque passage. De même pour un calcul de Sonar de plus de 20 minutes.
- Si Sonar rendait des mesures fausses pour tous les projets, chaque demande serait notée en échec.
- Le ménage est à lancer à la main, et rien n'empêche de le lancer pendant une analyse.
- Le script n'a pas été essayé sur un Mac.
