# Noms des actions en anglais

Date : 26/12/2026. Petite étape avant W1 (décision D49).

## Objectif
Que toutes les actions de GQS aient un nom anglais, avant d'écrire l'API web.

## Ce qui a été fait
- `gqs ajoute` devient `gqs add`, `gqs traite` devient `gqs process` ; `gqs analyse` ne change pas.
- `TreatCommand` devient `ProcessCommand`.
- Aucun changement de comportement : mêmes options, mêmes messages, mêmes codes de sortie, même file.

## Vérifications
- Relecture `gqs-reviewer` : aucun défaut dans le code ; tableau des étapes de `decisions.md` complété.
- `mvnw verify` complet, avec `-DforkCount=2` : 621 tests, 5 sautés, aucun échec, en 4 min 11.
- Vrai jar, avec une file vide à part : l'aide montre `analyse`, `add` et `process` ; `add` puis le même dépôt en
  majuscules répond « Déjà en attente » ; `process` sur la file vide sort avec le code 0 ; `ajoute` et `traite` sont
  refusés (code 2).

## Limites
- Les anciens noms sont refusés (code de sortie 2) : un script personnel qui les utilise est à corriger.
- Les fiches et décisions plus anciennes gardent les anciens noms.
