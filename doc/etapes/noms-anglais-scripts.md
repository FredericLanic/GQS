# Scripts en anglais

Date : 26/12/2026. Suite du renommage des commandes (décision D50).

## Objectif
Que les scripts d'`infra` et des hooks Git soient, eux aussi, en anglais : noms, options, messages et commentaires.

## Ce qui a été fait

| Avant | Maintenant |
|---|---|
| `infra/sonar/demarrer-sonar` | `infra/sonar/start-sonar` |
| `infra/sonar/arreter-sonar` | `infra/sonar/stop-sonar` |
| `infra/sonar/creer-barriere-gqs` | `infra/sonar/create-gqs-gate` |
| `infra/sonar/barriere-gqs.conditions` | `infra/sonar/gqs-gate.conditions` |
| `infra/sonar/creer-compte-gqs` | `infra/sonar/create-gqs-account` |
| `infra/sonar/menage-projets-gqs` | `infra/sonar/clean-gqs-projects` |
| `-Jours`, `-Supprimer` (`--jours`, `--supprimer`) | `-Days`, `-Delete` (`--days`, `--delete`) |
| `infra/sandbox/verifier-images` | `infra/sandbox/check-images` |
| `.githooks/nettoyer-branches.sh` | `.githooks/clean-branches.sh` |

Les messages et les commentaires des scripts et de `gqs-gate.conditions` sont traduits. Les workflows, le README et les
messages de GQS suivent : `barriere.yml` et `analyse-sonar.yml` cherchaient deux messages d'erreur en français.
`CLAUDE.md` et l'agent `gqs-reviewer` disent la nouvelle règle. Aucun changement de comportement.

## Vérifications
- ShellCheck et PSScriptAnalyzer : aucun défaut.
- Barrière, compte et ménage, en bash et en PowerShell, contre un faux Sonar : les anciens et les nouveaux scripts
  envoient les mêmes appels et sortent avec les mêmes codes, sur un Sonar neuf, déjà réglé, ou qui refuse le jeton.
- `clean-gqs-projects` : sans option il montre seulement ; avec `-Delete` ou `--delete` il ne supprime que le vieux
  projet ; `-WhatIf` ne supprime rien ; les anciennes options sont refusées.
- `start-sonar` et `stop-sonar` avec un faux Docker : les bons ordres partent. Pas essayés sur le vrai Sonar.
- `check-images` (les deux versions) : les trois images sont à jour.
- `clean-branches.sh` dans un dépôt jetable : la branche fusionnée est supprimée, l'autre est gardée.
- Relectures `gqs-reviewer` (noms, puis traduction) : aucun problème.
- `mvnw verify` complet après le renommage, avec `-DforkCount=2` : 621 tests, 5 sautés, aucun échec, en 3 min 12. La
  traduction, faite ensuite, ne touche aucun fichier Java.

## Limites
- Les anciens noms n'existent plus : un raccourci personnel qui les utilise est à corriger.
- Les skills `gqs-cloture` et `gqs-nettoyage` et les fichiers de workflow gardent leur nom français.
