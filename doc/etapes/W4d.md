# W4d : chacun ses demandes

Date : 01/01/2027. Quatrième des six étapes des comptes du site (décisions D73 et D79).
**Terminée** : PR 98 fusionnée le 01/01/2027.

## Objectif
Un utilisateur ne voit que ses demandes, avant que l'inscription n'en crée (W4e).

## Ce qui a été fait
- **Cœur** : `Requester` (ce poste, administrateur ou utilisateur), exigé par `ProjectQueue.add`, `RequestLookup` et
  `RequestRemoval`. `TrackedRequest` dit quel compte a ajouté la demande.
- **Base** : migration `V5__demandeur.sql`, colonne `account_id`. Une seule demande en attente par compte, dépôt et
  référence. La liste, son total, le suivi, les étapes et la suppression sont filtrés dans la requête.
- **Site** : la session garde le numéro du compte. Un administrateur voit la colonne « Par ».
- **API et ligne de commande** : elles voient tout, et ajoutent sans compte.

## Limites
- Aucune commande ne crée de compte utilisateur avant W4e : le filtrage est vérifié par les essais automatiques.
- Pas encore de quota : la limite de 100 demandes en attente est commune à tous.
- Un même dépôt ajouté par deux comptes est analysé deux fois.
- La liste de l'API ne dit pas qui a ajouté une demande.
- Pour une demande abîmée, la colonne « Par » reste vide.
- Un administrateur qui ajoute sur le site un dépôt déjà mis en file par `gqs add` crée une seconde demande.
- La session garde le rôle lu à la connexion (8 h au plus) : à revoir en W4f, avec la désactivation.
- Redémarrer le site et le worker avec les nouveaux jars : la base passe en version 5.

## Vérifications
- Build complet (`mvnw clean verify`, 01/01/2027, Windows, 18 min) : réussi, 1159 tests, 0 échec, 6 sautés ; seuils de
  couverture atteints.
- Relecture `gqs-reviewer` : aucune fuite trouvée, remarques reprises avant ce build.
- Pas d'essai à la main sur le site.

## Suite
W4e : l'inscription et le quota.
