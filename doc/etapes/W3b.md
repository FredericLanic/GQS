# W3b : saisir et supprimer dans un navigateur

Date : 29/12/2026. Deuxième des trois parties de W3 (décisions D63 et D64).

## Objectif
Ajouter un dépôt et supprimer une demande en attente depuis les pages, sans passer par l'API ni par `gqs add`.

## Ce qui a été fait
- Un formulaire en haut de la liste : adresse, et branche, étiquette ou commit au choix. Il mène à la demande, même si elle
  attendait déjà. Une adresse ou une référence refusée, ou une file pleine, s'affiche au-dessus des champs.
- « Supprimer cette demande » sur la page d'une demande en attente, puis une page de confirmation. Une demande illisible,
  qui n'a pas de page, se supprime depuis la liste.
- Protections : `Origin` obligatoire pour un formulaire, `form-action 'self'`, 4 Ko au plus, adresse refusée jamais réaffichée
  ni journalisée.
- Toute autre action refusée affiche « Action impossible », sans rechargement.
- Règles d'architecture : `PagesController` ne peut pas changer la file ; le web ne peut ni prendre ni terminer une demande.
- Le refus de supprimer (`RemovalRefusal`) et la lecture d'une saisie (`Submission`) sont communs à l'API et aux pages.

## Vérifications
- Build complet (`mvnw -T 2 verify`, 29/12/2026, Windows) : réussi, 898 tests, 0 échec, 6 sautés ; seuils de couverture
  atteints. Ensuite, seule la couleur du message de refus a changé (`style.css`).
- Relecture `gqs-reviewer` : rien de bloquant ; remarques reprises, sauf une : le navigateur refuse `GitHub.com` écrit avec
  des majuscules, que l'API accepte (corrigé le 30/12/2026).
- Vrai jar, sur une file d'essai, dans un navigateur : adresse mal écrite, référence refusée, ajout, annulation,
  suppression, demande illisible, écran étroit, thème sombre. Le navigateur envoie bien `Origin`.
- Pour cet essai, un relais local ajoutait le jeton, sans changer `Host` ni `Origin`.
- Fenêtre de connexion : essayée par Frédéric dans son navigateur, sans le relais ; connexion réussie.
- Pas essayé : les pages avec un vrai worker.

## Limites
- Après un refus, les champs sont à remplir de nouveau ; le navigateur arrête avant l'envoi la plupart des adresses mal écrites.
- Après une suppression, la liste revient sans message.
- Le détail du verdict vient avec W3c.
