# W4e : l'inscription et le quota

Date : 01/01/2027. Cinquième des six étapes des comptes du site (décisions D73 et D80), en deux PR.

## Objectif
Pouvoir s'inscrire sur le site, sans qu'un compte puisse occuper la file à lui seul.

## PR 1 : le quota
Aucun compte utilisateur ne peut encore être créé : le quota est en place avant l'inscription.

- **Cœur** : `RequestQuota` (3 demandes en attente, 10 ajouts sur 24 heures), donné par `Requester` au seul utilisateur ;
  `QuotaExceededException`.
- **Base** : les deux comptes sont lus dans la transaction de l'ajout. Pas de migration.
- **Site** : le formulaire est redonné avec le message du quota (`QUOTA_REACHED`, 429).

### Limites
- Une demande supprimée tant qu'elle attend ne compte plus dans les 10 ajouts, même après une analyse interrompue
  (panne, Ctrl+C, worker arrêté) : un dépôt qui provoquerait une panne échapperait à cette limite.
- Les dates sont comparées à la seconde près.
- Plusieurs comptes peuvent encore remplir les 100 places communes de la file.

### Vérifications
- Build complet (`mvnw clean verify`, 01/01/2027, Windows, 18 min) : réussi, 1174 tests, 0 échec, 6 sautés ; seuils de
  couverture atteints.
- Relecture `gqs-reviewer` : remarques reprises avant ce build.
- Pas d'essai à la main sur le site.

## PR 2 : l'inscription
À faire.
