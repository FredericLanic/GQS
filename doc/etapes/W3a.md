# W3a : lire les demandes dans un navigateur

Date : 29/12/2026. Première des trois parties de W3 (décision D63).

## Objectif
Suivre ses demandes dans un navigateur, sans passer par l'API ni par Swagger. Les pages lisent seulement.

## Ce qui a été fait
- `/analyses` : la liste, 20 demandes par page, la plus récente d'abord. `/` y mène.
- `/analyses/{id}` : l'état d'une demande, ses dates, le commit jugé ou la raison de l'échec ; rechargée toutes les 10 secondes
  tant qu'il n'y a pas de résultat. En attente, elle rappelle de lancer `gqs process --watch`.
- Thymeleaf, sans JavaScript ; une feuille de style, thème clair ou sombre, lisible sur un petit écran.
- Protections : textes toujours échappés, `Content-Security-Policy` sans script ni autre site, pas de cache.
- Erreurs des pages en HTML (`PageExceptionHandler`), celles de l'API en JSON.
- Nettoyage : `FailureCodes` traduit les erreurs à un seul endroit, pour l'API et les pages ; `RequestNumber` lit le numéro.

## Vérifications
- Build complet (`mvnw verify`, 29/12/2026, Windows) : réussi, 869 tests, 0 échec, 6 sautés ; seuils de couverture atteints.
- Relecture `gqs-reviewer` : rien de bloquant, remarques reprises, sauf une règle d'architecture à définir avec W3b.
- Tests sur les vraies pages : chaque état et chaque verdict, pages de la liste, demande abîmée, file illisible, texte piégé
  dans une raison d'échec, en-têtes, jeton demandé partout.
- Vrai jar, sur une file d'essai remplie à la main, dans un navigateur : liste, suivi, erreur, écran étroit, thème sombre,
  rechargement. Un relais local ajoutait le jeton : la fenêtre de connexion du navigateur n'a pas été essayée.
- Pas essayé : les pages avec un vrai worker ; dans un navigateur, les corrections faites après la relecture.

## Limites
- La page ne sait pas si le worker tourne, ni à quelle étape en est l'analyse (D54).
- Reçoivent la réponse JSON de l'API : une adresse inconnue, un jeton refusé, une méthode ou un format refusé, et une panne
  pendant l'affichage d'une page.
- Le détail du verdict vient avec W3c, la saisie et la suppression avec W3b.

Depuis D66 (29/12/2026), la page montre les étapes d'une analyse en cours et donne la commande complète du worker : voir `W3d.md`.
