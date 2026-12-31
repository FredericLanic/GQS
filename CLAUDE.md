# GQS : règles de travail

Répondre en français, avec des mots simples. Le plan, la pile technique et les décisions sont dans `decisions.md` ;
le mode d'emploi est dans `README.md`.

## Accord
- Aucune branche, modification, build, commit ou push sans un « vas-y » explicite de Frédéric.
- Montrer le diff avant chaque commit.
- Frédéric fusionne lui-même les PR : préparer la PR, donner son lien et l'état des contrôles, puis s'arrêter.

## Git
- Une branche par étape, depuis `develop` ; PR vers `develop`, en merge commit.
- Améliorations au passage (boy-scout) : commits `[Nettoyage]` à part.
- Après la fusion d'une PR, le nettoyage des branches est automatique : GitHub supprime la distante, le hook `.githooks/post-merge` la locale (à activer une fois : `git config core.hooksPath .githooks`). `/gqs-nettoyage` le fait à la main.
- Chaque PR contient sa documentation, en commit `[Doc]` : `README.md`, `doc/etapes/Gx.md`, `decisions.md`.
- Fin de session : `/gqs-cloture` (journal, `decisions.md`, fiche d'étape). Fin d'étape : `/gqs-cloture complete`, qui met aussi à jour le tableau de bord local (`~/Documents/Claude/gqs/dashboard`), les pages web (`~/Documents/Claude/gqs/pages`), sauvegarde les sessions et rend un rapport.

## Qualité
- Couverture d'au moins 80 % par classe ; barrière SonarCloud verte.
- Aucune exception dans Sonar : une alerte se corrige dans le code (D76).
- Code en anglais, commentaires en français ; les scripts (`.sh`, `.ps1`, hooks Git, `gqs-gate.conditions`) sont tout en anglais, messages et commentaires compris (D50).
- En-tête AGPL v3 dans chaque fichier de code : « Copyright (C) 2026  Frédéric Lanic ».
- Clean Code et Clean Architecture : `gqs-core` ne dépend que du JDK ; les outils extérieurs sont dans `gqs-adapters`.
- Avant d'ouvrir une PR : faire relire le diff par l'agent `gqs-reviewer` (règles du projet et du livre Clean Code).
- Le dépôt analysé est écrit par un inconnu : ses fichiers sont lus avec méfiance, rien n'en est exécuté hors du
  bac à sable.

## Poste
- Seulement des Java LTS (17, 21, 25 ; 29 à sa sortie) : dans GQS, dans les images du bac à sable et dans les mises à jour de Dependabot (D26).
- Java 25 : `JAVA_HOME` sur `C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot`.
- Construire : `.\mvnw.cmd verify` (PowerShell). Docker doit tourner pour les tests du bac à sable.
- Python : `py`.
