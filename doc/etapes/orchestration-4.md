# Orchestration, étape 4 : le worker dans le cœur

Date : 02/01/2027. Décision D85.

## Objectif
La boucle du worker porte des règles métier (attendre de plus en plus après une panne, ne pas prendre un Ctrl+C pour une
panne, ne garder la place d'analyse que pendant un passage) : elle quitte `gqs-cli` pour le cœur, sans rien changer à ce
que fait GQS. C'est la dernière étape de D85.

## Ce qui a été fait
- La boucle de `QueueWatch` devient le cas d'usage `WatchQueue`, dans `com.kycox.gqs.core.analysis`. `WatchPauses`, les
  attentes, la suit.
- Il passe par quatre interfaces : `QueuePass` (un passage), `AnalysisSlot` (la place d'analyse, tenue par le verrou de
  `gqs-cli`), `WorkerStop` (le Ctrl+C) et `WatchListener` (ce qui est annoncé).
- La liste des pannes reste dans `gqs-cli` (`ExpectedFailures`), qui s'en sert aussi pour les commandes : le cœur la
  reçoit.
- `gqs-cli` garde les messages, dans `ConsoleQueueWatch`.

## Vérifications
- Nouveau `WatchQueueTest` dans le cœur, sans attente réelle. `QueueWatchTest` devient `ConsoleQueueWatchTest` : seuls
  les types et l'assemblage changent.
- Relecture `gqs-reviewer` : aucun changement de comportement ; remarques reprises.
- `mvnw verify` complet sous Windows (02/01/2027) : 1 282 tests, 6 sautés, aucun échec, en 16 min 17 ; la couverture
  demandée est atteinte dans chaque module.
