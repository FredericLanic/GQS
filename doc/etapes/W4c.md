# W4c : connexion au site et limite d'essais

Date : 01/01/2027. Troisième des six étapes des comptes du site (décisions D73 et D77), en deux PR.

## Objectif
Se connecter au site avec un mot de passe et un TOTP, avec un nombre d'essais limité.

## PR 1 : le cœur, la base et la limite d'essais
Le site ne change pas encore.

- **Cœur** (`core.login`) : `PasswordLogin` (premier facteur), `SecondFactorLogin` (code, code de secours ou activation
  du TOTP), `LoginThrottle` (limite d'essais), et les ports `AccountLookup`, `PasswordVerifier`, `AttemptStore`.
- **Base** : migration `V4__essais_connexion.sql`, table `login_attempt` ; `PostgresAttemptStore` ; recherche d'un compte
  par son nom.
- **Commande** : `gqs reset-login-attempts` remet à zéro la limite d'essais.
- **Empreinte** : `Argon2PasswordHasher` vérifie un mot de passe avec les réglages écrits dans l'empreinte, bornés, et
  compare en temps constant.

### Essai de l'application du téléphone (31/12/2026)
Avec un secret jetable, Secure SignIn calcule bien en SHA-256 (3 codes justes sur 3). D'autres essais, avant, donnaient
des codes en SHA-1 : toutes les applications ne conviennent pas, ce que l'inscription (W4e) devra dire.

### Limites
- Rien n'appelle encore ces classes : la connexion reste le jeton local (D59).
- Les calculs Argon2 simultanés (19 Mio chacun) ne sont bornés que par les 8 requêtes que le serveur web traite à la fois.
- Un essai écrit dans la base sous le verrou commun des écritures, comme la file.
- PIT ne juge toujours que `core.totp`.
- Un programme qui insiste peut retarder le titulaire au mot de passe tant qu'il tourne (D77) ;
  `gqs reset-login-attempts` remet les compteurs à zéro.
- Si les réglages Argon2 sont renforcés, les anciennes empreintes ne coûteront plus le même temps que le calcul fait
  pour un nom inconnu : il faudra les recalculer à la connexion.

## PR 2 : la session et les pages
À faire : Spring Security, pages de connexion et d'activation (QR code, codes de secours), déconnexion, durée maximale
de session, jeton local réservé à `/api/**`, essai d'un mot de passe accentué créé dans la console Windows.
