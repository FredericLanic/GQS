# Orchestration, étape 2 : déplacer le jugement dans le cœur

Date : 02/01/2027. Décision D85.

## Objectif
Le déroulement d'une analyse porte des règles métier : il quitte `gqs-cli` pour le cœur, sans rien changer à ce que
fait GQS.

## Ce qui a été fait
- `AnalysisRun` devient le cas d'usage `JudgeRepository`, dans `com.kycox.gqs.core.analysis`, avec `AnalysisListener`,
  `StepTracker`, `StopSignal` et `SecurityScanners`.
- `VerdictWriter.write`, qui n'écrivait rien, devient `VerdictRenderer.render`.
- L'arrêt des recherches de sécurité au Ctrl+C reste dans `gqs-cli` : `InterruptibleScanners` remplace la méthode
  `SecurityScanners.interruptible()`, car le cœur ne connaît pas les décorateurs.
- `AnalysisRunTest` devient `JudgeRepositoryTest` et suit le code dans `gqs-core`, avec `AnalysisFixture`.
  `ConsoleAnalysisTest`, qui s'en servait, a son propre faux, réduit à un build en échec.
- Nouvelle règle ArchUnit dans `gqs-web` : le web ne dépend pas de `core.analysis` (D52). Essayée avec une dépendance
  interdite ajoutée puis retirée : elle échoue bien.

## Vérifications
- Aucune assertion existante n'a changé. `ConsoleAnalysisTest` passe maintenant par un build en échec, et non plus
  réussi : le dossier de travail est traité de la même façon quel que soit le résultat.
- Relecture `gqs-reviewer` : aucun défaut de comportement, de sécurité ni d'architecture.
- `mvnw verify` complet sous Windows (02/01/2027) : 1 254 tests, 6 sautés, aucun échec, en 18 min 51 ; la couverture
  demandée est atteinte dans chaque module.

## Suite
Étape 3 : `QueuePass`. Étape 4 : `QueueWatch`.
