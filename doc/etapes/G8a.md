# G8a : le cœur du verdict

Date : 21/12/2026. Première moitié de G8. Le cœur du verdict, dans `gqs-core`, sans Sonar, sans Docker et sans changer la
commande `gqs analyse` (le branchement est le travail de G8b).

## Objectif
Un verdict clair, par techno et pour le dépôt entier, qui dit pourquoi il refuse et qui donne le code de sortie.

## Ce qui a été fait
- `Verdict` : `PUBLISHABLE` (0), `REJECTED` (1), `UNCERTAIN` (1).
- `CheckResult` : un contrôle, avec sa portée (`global`, `java`, `typescript`), son nom, son état (`PASSED`, `FAILED`,
  `NOT_EVALUATED`), la valeur mesurée et le seuil, en texte.
- `Judgement` : la liste des contrôles ; le verdict s'en déduit. Un échec refuse tout le dépôt, une mesure manquante rend
  incertain, aucun contrôle rend incertain. `reasons()` donne les échecs puis les non évalués.
- `CoverageCheck` : compare une couverture à un minimum. Une couverture absente est non évaluée, jamais zéro.

## Vérifications
- `mvnw verify` du module `gqs-core` : 14 tests de plus dans `JudgementTest`, couverture de 100 % des lignes pour les cinq classes.
- Relecture `gqs-reviewer` : deux défauts corrigés. Le texte affiché pouvait contredire le statut (79,96 affiché « 80.0 % » mais échoué) : la couverture est arrondie à une décimale avant la comparaison. Une couverture absurde (NaN, infinie, hors de 0 à 100) est maintenant non évaluée (« invalide ») au lieu de passer ou d'échouer.
- Pas de `mvnw verify` complet : seul `gqs-core` change, et rien ne l'utilise encore.

## Limites
- Rien n'est branché : `gqs analyse` ne rend pas encore de verdict (G8b).
- Un seul contrôle existe (la couverture). Les autres motifs de refus (barrière Sonar, build, projet sans test, rapport
  suspect, I08) viennent en G8b et après.
- Les seuils par techno restent à décider (idée I10).
- `CheckResult` garde la valeur et le seuil en texte français, déjà formatés : le futur JSON ne pourra pas les comparer. À décider avant G8b (nombres dans le cœur, formatage à l'affichage).
