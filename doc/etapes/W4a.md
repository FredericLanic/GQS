# W4a : la base des comptes

Date : 31/12/2026. Première des six PR des comptes du site (décision D73).

## Objectif
Pouvoir enregistrer un compte, avec son rôle et l'empreinte de son mot de passe. Le site ne change pas encore.

## Ce qui a été fait
- **Cœur** : `Username` (3 à 32 caractères sûrs, casse ignorée), `Password` (12 à 128 caractères, jamais affiché, effacé
  après usage, mis en forme Unicode NFC), `AccountRole` (`USER`, `ADMIN`), ports `PasswordHasher` et `AccountRegistry`, cas d'usage
  `CreateAccount`.
- **Base** : migration `V2__comptes.sql`, table `account`. La connexion, les migrations et le verrou des écritures passent
  de la file à `GqsDatabase`, commune à la file et aux comptes ; la migration V1 n'a pas changé, elle a été déplacée.
- **Empreinte** : `Argon2PasswordHasher`, au format `$argon2id$…` qui porte ses réglages. Nouvelle dépendance :
  Bouncy Castle (`bcprov-jdk18on`).
- **Commande** : `gqs create-admin <nom>`. Le mot de passe n'est lu que sur un terminal, jamais en argument.

## Limites
- Aucun compte ne sert encore à se connecter : le jeton local reste la seule entrée (D59).
- Rien ne supprime un compte ni ne change un mot de passe avant W4f.
- Seule la longueur du mot de passe est contrôlée.
- Un nom déjà pris n'est signalé qu'après la saisie du mot de passe.
- Les accents saisis dans la console Windows sont à vérifier en W4c : la forme NFC ne corrige pas un mauvais encodage.

## Vérifications
- Build complet (`mvnw clean verify`, 31/12/2026, Windows, 13 min) : réussi, 1026 tests, 0 échec, 6 sautés ; seuils de
  couverture atteints.
- Relecture `gqs-reviewer` : remarques reprises avant ce build.
- Jar final : `create-admin` sans terminal est refusé (code 2), et l'empreinte Argon2 se calcule.
- Essai réel (31/12/2026, PowerShell, vrai jar, base jetable) : mot de passe trop court et saisies différentes
  refusés, compte administrateur créé, nom déjà pris refusé.
- Fusionnée (PR 89, 31/12/2026), puis compte administrateur créé dans la base du poste (migration V2 appliquée).

## Suite
W4b : TOTP et codes de secours, sans les brancher au site. À vérifier d'abord : ce que Spring Security apporte pour le
TOTP ; le secret devra être chiffré, avec une clé hors de la base.
