# W4c : connexion au site et limite d'essais

Date : 01/01/2027. Troisième des six étapes des comptes du site (décisions D73, D77 et D78), en deux PR.
**Terminée** : PR 95 et 96 fusionnées le 01/01/2027.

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
- À la PR 1, rien n'appelait encore ces classes.
- Les calculs Argon2 simultanés (19 Mio chacun) ne sont bornés que par les 8 requêtes que le serveur web traite à la fois.
- Un essai écrit dans la base sous le verrou commun des écritures, comme la file.
- PIT ne juge toujours que `core.totp`.
- Un programme qui insiste peut retarder le titulaire au mot de passe tant qu'il tourne (D77) ;
  `gqs reset-login-attempts` remet les compteurs à zéro.
- Si les réglages Argon2 sont renforcés, les anciennes empreintes ne coûteront plus le même temps que le calcul fait
  pour un nom inconnu : il faudra les recalculer à la connexion.

## PR 2 : la session et les pages
Le site demande maintenant un compte (D78).

- **Sécurité** (Spring Security) : une chaîne pour les pages (session, jeton anti-CSRF), une pour l'API et Swagger (jeton
  local). Session de 30 min d'inactivité et 8 h au plus.
- **Pages** : connexion, code, activation du TOTP avec QR code (ZXing), codes de secours, déconnexion.
- **Cœur** : savoir si un TOTP est actif sans lire son secret (un code de secours marche encore si la clé est perdue), et
  réafficher un secret en attente sans le remplacer.
- Le lien « Rapport complet, en JSON » disparaît de la page d'une demande : l'API demande le jeton.

### Limites
- Tant que le TOTP n'est pas activé, le mot de passe suffit à le faire avec son propre téléphone.
- Pas de changement de mot de passe, de nouveau QR code ni de nouveaux codes de secours avant W4f.
- Les cookies de `127.0.0.1` sont partagés entre les ports : un autre serveur de ce poste que vous ouvrez dans le même
  navigateur (un conteneur, par exemple) reçoit `GQS_SESSION` et pourrait rejouer la session.
- Tout compte connecté voit toutes les demandes jusqu'à W4d ; seuls des administrateurs existent d'ici là.
- Essayé le 01/01/2027 sur une base jetable : la page de connexion s'affiche, puis connexion réussie avec le QR code
  scanné par Secure SignIn.
