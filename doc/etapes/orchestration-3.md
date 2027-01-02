# Orchestration, étape 3 : le passage sur la file dans le cœur

Date : 02/01/2027. Décision D85.

## Objectif
Le passage sur la file porte des règles métier (rendre une demande, ne rien enregistrer après un Ctrl+C, ne pas accuser
un dépôt pendant une panne) : il quitte `gqs-cli` pour le cœur, sans rien changer à ce que fait GQS.

## Ce qui a été fait
- La logique de `QueuePass` devient le cas d'usage `ProcessQueue`, dans `com.kycox.gqs.core.analysis`.
- Il passe par deux interfaces : `RequestJudge` (juger le dépôt d'une demande) et `QueueListener` (ce qui est
  annoncé). Il rend une `Conclusion` : un verdict, un échec avec sa raison, ou une interruption.
- `gqs-cli` garde les textes et les étapes à noter, dans `ConsoleQueuePass`.
- `QueueWatch` ne change pas : c'est l'étape 4.

## Vérifications
- Nouveau `ProcessQueueTest` dans le cœur, et un test de plus dans `ProcessCommandTest` sur la ligne de résumé d'un
  échec. Aucune assertion existante n'a changé.
- Relecture `gqs-reviewer` : aucun changement de comportement ; remarques reprises.
- `mvnw verify` complet sous Windows (02/01/2027) : 1 270 tests, 6 sautés, aucun échec, en 22 min 01 ; la couverture
  demandée est atteinte dans chaque module.

## Limites
- Si le jugement se dit interrompu sans que le passage sur la file ait vu le Ctrl+C, la demande n'est ni enregistrée ni
  rendue. Ce cas, presque impossible, existait avant et reste tel quel.

## Suite
Étape 4 : `QueueWatch`.
