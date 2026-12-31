# W4b : TOTP et codes de secours

Date : 31/12/2026. Deuxième des six PR des comptes du site (décisions D73 et D75).

## Objectif
Savoir créer et vérifier un second facteur. Le site ne change pas encore.

## Ce qui a été fait
- **Cœur** (`core.totp`, JDK seul) : calcul TOTP et Base32, `TotpEnrolment` (un secret en attente, activé par un premier
  code, qui donne dix codes de secours), `SecondFactor` (code TOTP ou code de secours, à usage unique), port
  `TotpRegistry`.
- **Base** : migration `V3__totp.sql`, tables `totp` et `recovery_code` ; `PostgresTotpRegistry`.
- **Chiffrement** : AES-256-GCM, lié au numéro du compte ; clé `~/.gqs/totp.key`, hors de la base.
- **Nettoyage** : l'écriture d'un fichier de secret, commune au jeton de l'API et à la clé TOTP (`OwnerOnlyFile`) ;
  l'ouverture de la base par les comptes (`AccountDatabase`). Règle ArchUnit du cœur élargie à `javax.crypto`, qui est
  dans le JDK.
- **PIT** 1.31.1 (`pitest-junit5-plugin` 1.2.3) sur `core.totp`, pendant `verify`, seuil 100 %.

## Limites
- HMAC-SHA256, et non SHA-1 (aucune exception dans Sonar) : une application qui ignore l'algorithme annoncé donne des
  codes refusés, et une saisie à la main du secret n'annonce aucun algorithme. À essayer avec l'application du téléphone
  avant W4c.
- Aucun compte ne s'en sert encore : la connexion vient en W4c, qui devra **limiter les essais**.
- Pas de QR code : il viendra avec l'écran qui montre le secret.
- Perte du téléphone et des codes, changement de clé : rien avant W4f.
- W4f, avant de supprimer un TOTP : `version` repart alors à 1, et `acceptStep` ne la vérifie pas.
- PIT ne juge que `core.totp` : le chiffrement et la base n'ont que des tests ordinaires.
- Pas vérifié : GQS qui s'analyse lui-même (le greffon PIT doit être téléchargé avant l'étape hors ligne).

## Vérifications
- Build complet (`mvnw clean verify`, 31/12/2026, Windows, 10 min) : réussi, 1080 tests, 0 échec, 6 sautés ; seuils de
  couverture atteints.
- Relecture `gqs-reviewer` : remarques reprises avant ce build.
- Valeurs des RFC 4648 et 6238 (SHA-256).
- PIT : 71 mutants, tous détectés (l'un par dépassement de temps : sa boucle ne finit plus).
- PR 93 fusionnée le 31/12/2026 : contrôles verts, barrière SonarCloud comprise, sans exception (D76).

## Suite
W4c : connexion au site et limite d'essais. Le compte administrateur activera son TOTP à sa première connexion.
