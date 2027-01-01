# W4f : la désactivation et la gestion du compte

Date : 01/01/2027. Dernière des six étapes des comptes du site (décisions D73 et D83), en deux PR.

## PR 1 : la désactivation
- **Cœur** : `AccountAdministration` (liste, désactiver, réactiver), `AccountAccess` (la version des sessions d'un compte),
  `AbandonedAccounts` ; `PasswordLogin` refuse un compte désactivé ; `SignUp` supprime d'abord les comptes jamais activés.
- **Base** : migration `V7__comptes_desactives.sql` (`disabled_at`, `session_version`, `activated_at`, repris des TOTP déjà
  actifs). Le worker ne prend plus les demandes d'un compte désactivé.
- **Site** : page `/accounts` pour les administrateurs ; le compte est relu à chaque page et entre les deux facteurs.
- Redémarrer le site et le worker avec les nouveaux jars : la base passe en version 7.

### Limites
- Une analyse déjà commencée d'un compte désactivé se termine.
- Ses demandes en attente restent affichées « en attente ». Après réactivation, la file peut dépasser 100 demandes.
- Une page demandée au moment même de la désactivation peut encore s'afficher.
- Un seul clic désactive un compte, sans confirmation : la réactivation le rend.
- Rien n'est noté de qui a désactivé quel compte.
- Les comptes jamais activés d'avant cette version sont supprimés à la première inscription après 24 heures.

### Vérifications
- Build complet (`mvnw clean verify`, 01/01/2027, Windows, 16 min) : réussi, 1209 tests, 0 échec, 6 sautés ; seuils de
  couverture atteints.
- Relecture `gqs-reviewer` : remarques reprises avant ce build.
- Pas d'essai à la main sur le site.

## Suite
PR 2 : « Mon compte » (mot de passe, téléphone, codes de secours) et le dépannage en ligne de commande.
