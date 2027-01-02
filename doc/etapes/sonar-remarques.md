# Remarques de SonarCloud

Date : 02/01/2027. Petite PR `[Nettoyage]` (idées I25 et I43, décision D76).

## Objectif
Corriger les 6 remarques ouvertes de SonarCloud sur `develop`, sans aucune exception.

## Ce qui a été fait
- Cinq noms ne différaient que par la casse d'un autre nom (java:S1845) :
  - `LIST` devient `PAGE` dans `AccountsController` et `PagesController`, comme dans `MyAccountController` ;
  - `IMAGE` devient `DEFAULT_IMAGE` dans les réglages de Gitleaks, Trivy et SpotBugs.
- Un test de `SonarClientTest` n'avait pas d'assertion (java:S2699) : il vérifie maintenant que l'attente se termine sans
  exception.
- Aucun changement de comportement : mêmes adresses, mêmes droits d'accès, mêmes images.

## Vérifications
- Relecture `gqs-reviewer` : aucune régression.
- `mvnw verify` complet sous Windows (02/01/2027) : 1 240 tests, 6 sautés, aucun échec, en 18 min 22.

## Limites
- SonarCloud ne dira qu'après l'analyse de la PR si les 6 remarques sont fermées.
- `MyAccountController` a lui aussi une constante `PAGE` et une méthode `page()`. SonarCloud ne l'avait pas signalé ; à
  regarder dans l'analyse de la PR. Elle l'a été ensuite : corrigé dans `doc/etapes/nettoyage-dette.md`.
