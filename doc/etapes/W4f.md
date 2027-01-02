# W4f : la désactivation et la gestion du compte

Date : 01/01/2027. Dernière des six étapes des comptes du site (décisions D73 et D83), en deux PR.

## PR 1 : la désactivation (PR 104, fusionnée)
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

## PR 2 : « Mon compte » et le dépannage (D84)
- **Cœur** : `Reauthentication` (mot de passe puis code), `ChangePassword`, `TotpRenewal` (téléphone, codes de secours),
  `ResetAccount` ; un code accepté est lié à la version de son secret.
- **Base** : migration `V8__changement_telephone.sql` (`totp_replacement`).
- **Site** : page `/account`, liée en haut de chaque page.
- **Ligne de commande** : `gqs reset-account <nom>`.
- Redémarrer le site et le worker avec les nouveaux jars : la base passe en version 8.

### Limites
- Changer de téléphone ne change pas les codes de secours : ils se renouvellent à part.
- Un essai refusé à la nouvelle identification compte comme un essai de connexion.
- Un code de secours utilisé pour s'identifier est consommé, même si le changement est abandonné ensuite.

### Vérifications
- Build complet (`mvnw clean verify`, 02/01/2027, Windows, 22 min) : réussi, 1240 tests, 0 échec, 6 sautés ; seuils de
  couverture atteints. Il porte sur le code de cette PR, corrections de la relecture comprises.
- Relecture `gqs-reviewer` : aucune faille bloquante. Corrigés : un changement réussi qui finissait en erreur si la
  session était fermée au même moment, la confirmation du téléphone à la fin du délai, et un essai qui n'ouvrait pas de
  seconde session. Laissés : `reset-account` garde l'ancien secret TOTP, inactif ; quelques renvois vers la page expirée
  sans essai ; les six paramètres de `changePassword` ; un paramètre mal nommé dans `PostgresTotpRegistry`.
- L'essai de la limite de connexion dépendait de la vitesse du poste : il prolonge maintenant l'attente dans la base.
