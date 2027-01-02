# Orchestration, étape 1 : découpler sur place

Date : 02/01/2027. Décision D85.

## Objectif
Préparer le déplacement de l'orchestration des analyses vers le cœur : `AnalysisRun` ne doit plus connaître le
terminal ni l'écriture du JSON.

## Ce qui a été fait
- `AnalysisRun` passe par quatre interfaces : `AnalysisListener` (ce qui est annoncé), `StepTracker` (les étapes),
  `StopSignal` (le Ctrl+C) et `VerdictWriter` (le JSON). Elles restent dans `gqs-cli`.
- `ConsoleAnalysis` ouvre et supprime le dossier de travail ; `ConsoleAnalysisListener` écrit dans le terminal.
- Les trois recherches de sécurité sont arrêtées au Ctrl+C par un décorateur chacune, comme l'analyse Sonar.
- Les libellés des étapes sont réunis dans `Progress`.
- Aucun changement de comportement voulu : mêmes messages, mêmes textes enregistrés, mêmes codes de sortie. Deux
  écarts internes :
  - le JSON du verdict est préparé en mémoire à la fin de chaque analyse, même sans `--json` ;
  - l'arrêt d'une recherche de sécurité se fait à l'intérieur de son étape, comme pour Sonar. Pendant un Ctrl+C, la
    fin de l'étape peut donc être notée plus tard, ou pas du tout.

## Vérifications
- Aucune assertion existante n'a changé. Quatre tests de commandes passent maintenant des recherches de sécurité vides
  à leur assemblage.
- Relecture `gqs-reviewer` : aucun défaut de comportement ; remarques reprises.
- `mvnw verify` complet sous Windows (02/01/2027) : 1 253 tests, 6 sautés, aucun échec, en 16 min 52.

## Limites
- `AnalysisRun` est encore dans `gqs-cli` : il passe dans le cœur à l'étape 2.
