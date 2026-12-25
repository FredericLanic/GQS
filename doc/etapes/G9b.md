# G9b : la file d'attente, le traitement

Date : 25/12/2026. Deuxième des trois parties de G9 (décision D47).

## Objectif
Juger un par un les dépôts mis en attente par `gqs ajoute`, sans en perdre un seul en cas de panne ou d'arrêt.

## Ce qui a été fait
- Remaniement, sans nouveau comportement : le déroulement d'une analyse sort d'`AnalyseCommand` vers `AnalysisRun`, qui
  rend un résultat typé (jugé, build en échec, interrompu). `Adapters` regroupe les 9 paramètres de
  `GqsCommand.commandLine` (reste de G9a). Deux différences : le fichier de `--json` est écrit après le nettoyage
  du bac à sable et du clone, et non plus avant ; la ligne « Dossier » de `--keep` s'affiche donc avant « Verdict JSON ».
- `TreatCommand` : la commande `gqs traite`, ses règles de panne et son résumé.
- `AnalysisLock` : une seule analyse à la fois, pour `analyse` et `traite`.
- `ProjectQueue` : prendre la prochaine demande, enregistrer un verdict ou un échec. Schéma `V2__resultats.sql`.

## Vérifications
- Tests : deux dépôts de suite, build en échec, dépôt et référence absents, panne de réseau, de Docker et de Sonar,
  scanner en échec avec Sonar en bonne santé, Ctrl+C pendant le clone et pendant un contrôle de sécurité, verrou pris,
  passage de la version 1 à la version 2 de la base, ligne modifiée hors de GQS.
- Relecture `gqs-reviewer`, corrigé : une panne de Docker au lancement du scanner était notée « échec » pour toute la
  file ; un verdict « incertain » ou un build en échec dû à une panne était enregistré ; un résultat dont la demande a
  disparu était perdu sans message.
- `mvnw verify` complet : 597 tests, 5 sautés, aucun échec. Avec `-DforkCount=2` (deux classes de test à la fois),
  il dure 2 min 48 au lieu de 4 min 55.
- Vrai jar : file vide, verrou tenu par un autre programme, puis libéré quand ce programme est tué.
- Essai réel du 25/12/2026, avec le vrai Sonar : un dépôt inexistant est noté en échec et la file continue ; Ctrl+C
  pendant le build de GQS le laisse en attente ; relancé, `gqs traite` le reprend et garde son verdict (commit `56daeb1`,
  publiable avec avertissements, couverture 96,6 %, 1 avertissement SpotBugs attendu : `ProcessDockerCli`).

## Limites
- Aucune commande n'affiche la file ni les anciens verdicts : ils sont dans `~/.gqs/queue.db`.
- Une panne du réseau pendant le téléchargement des dépendances ressemble à un build en échec : la demande est notée en
  échec, à remettre avec `gqs ajoute`.
- Un jeton Sonar valide mais sans le droit d'analyser fait échouer le scanner : chaque demande est notée en échec.
- Un dépôt trop gros pour être cloné en 10 minutes, ou dont Sonar rend des mesures inattendues, est pris pour une panne :
  il arrête la file à chaque passage (après les autres), et aucune commande ne le retire. Revu en G9c (D48).
- Une ligne de la base modifiée hors de GQS est écartée sans message ; la raison est dans la base.
- Une panne de Gitleaks, Trivy ou SpotBugs seuls (Sonar répond) ne stoppe pas la file : le verdict est « incertain », comme avec `gqs analyse`.
- Après un Ctrl+C, le résumé n'est pas affiché ; les résultats déjà obtenus sont bien dans la base.
- Ajouter un dépôt pendant qu'il est jugé répond « Déjà en attente ».
- Les demandes terminées ne sont jamais supprimées.
