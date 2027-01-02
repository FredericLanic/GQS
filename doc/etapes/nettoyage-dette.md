# Nettoyage de la dette

Date : 02/01/2027. Petite PR `[Nettoyage]` (idées I12, I21 et I45, décision D76).

## Objectif
Corriger la remarque ouverte de SonarCloud et trois petites dettes, sans changement de comportement.

## Ce qui a été fait
- java:S1845 : dans `MyAccountController`, la méthode `page` devient `showAccount` (elle ne différait de la constante
  `PAGE` que par la casse).
- I45 : `JudgeRepository.run` devient `judge` (sa méthode privée `judge` devient `judgeBuiltProject`) et
  `VerdictJson.write`, qui n'écrit rien, devient `render`.
- I12 : un test de `LauncherTest` vérifie que la version de Java exigée par `Launcher` est celle pour laquelle GQS est
  compilé.
- I21 : `CodeSecurityCheck.shown` reçoit les exemples d'une priorité, au lieu de tous les exemples et d'un booléen.

## Vérifications
- Relecture `gqs-reviewer` : aucun bug ni changement de comportement ; remarques reprises.
- `mvnw verify` complet sous Windows (02/01/2027) : 1 283 tests, 6 sautés, aucun échec, en 36 min 35 ; la couverture
  demandée est atteinte dans chaque module.

## Limites
- SonarCloud ne dira qu'après l'analyse de la PR si la remarque est fermée.
