# G8b : le verdict JSON

Date : 21/12/2026. Seconde moitié de G8. Le cœur du verdict (G8a) est branché dans `gqs analyse`.

## Objectif
Que `gqs analyse` dise `publiable`, `refusé` ou `incertain`, sorte avec le code du verdict et sache écrire le verdict en JSON.

## Ce qui a été fait
- **`CheckResult` en nombres** (D39) : valeur et seuil sont des `OptionalDouble`, avec une explication courte. La
  couverture est arrondie à une décimale avant la comparaison ; absente ou impossible, elle est « non évaluée ».
- **`QualityChecks`** : tire d'un rapport de qualité deux contrôles sur le dépôt entier, la barrière « GQS » (avec ses
  conditions refusées en détail) et la couverture (minimum 80 %).
- **`VerdictJson`** (`gqs-adapters`) : le JSON numéroté (`format` 1). Une valeur absente est `null`.
- **`gqs analyse`** : écrit le verdict après le rapport, sort avec son code (D38), et accepte `--json <fichier>`. Un fichier
  demandé et non écrit est un échec (code 1). L'ancien fichier est supprimé dès le début : si l'analyse échoue avant le
  verdict, il n'y a pas de JSON, et un lecteur ne voit jamais le verdict d'un autre commit.
- Le README décrit le verdict, l'option et les nouveaux codes de sortie.

## Vérifications
- `mvnw verify` complet, couverture de 80 % par classe tenue : 357 tests (core 123, adapters 170 dont 5 sautés, cli 64).
- Tests : `QualityChecksTest`, `VerdictJsonTest`, et dans `GqsCommandTest` le verdict affiché, le code de sortie 0 ou 1,
  le JSON d'un dépôt publiable et d'un dépôt refusé, un fichier impossible à écrire.
- **Essai réel du 21/12/2026** sur Ladybug (commit `23661ef`) : verdict `publiable`, code de sortie 0, JSON écrit
  avec le format 1 (couverture 97,1 %, barrière « GQS » réussie). Détail dans `G8c.md`.

## Limites
- Seulement deux contrôles, sur le dépôt entier. Le détail par techno (java, typescript) demande des mesures Sonar par
  fichier, à vérifier sur un vrai Sonar (G8c).
- Les rapports de couverture viennent du build d'un inconnu : la parade contre un rapport fabriqué (I08) n'est pas faite.
  Une couverture impossible est refusée, une couverture fabriquée mais plausible ne l'est pas.
- Un projet sans test dont le `pom.xml` saute les tests a une couverture absente : il sort « incertain », pas « publiable ».
- Le JSON a un numéro de format, mais aucun lecteur n'existe encore (file d'attente G9, web).
