# W3c : lire le verdict dans un navigateur

Date : 29/12/2026. Dernière des trois parties de W3 (décisions D63 et D65).

## Objectif
Comprendre un verdict depuis la page de sa demande, sans ouvrir le rapport JSON.

## Ce qui a été fait
- Un tableau des contrôles : nom, portée, résultat, et mesure ou explication. Ce qui bloque vient d'abord.
- Les mesures de Sonar : couverture, duplication, lignes par langage, bugs, vulnérabilités, points sensibles, notes.
- Une mesure absente est « non mesurée », jamais zéro.
- Un rapport abîmé, d'un autre format ou qui contredit la file n'est pas affiché : la page garde le verdict et le dit.
- `VerdictReport` relit le rapport, `VerdictView` le met en forme ; l'API et le format JSON ne changent pas.

## Vérifications
- Build complet (`mvnw -T 2 verify`, 29/12/2026, Windows) : réussi, 940 tests, 0 échec, 6 sautés ; seuils de couverture
  atteints.
- Relecture `gqs-reviewer` : un défaut bloquant, corrigé et testé (un champ `null` dans le rapport donnait une erreur 500) ;
  les autres remarques sont reprises.
- Vrai jar, dans un navigateur, sur une copie d'une vraie file : deux vrais rapports, un rapport modifié pour montrer chaque
  résultat, un rapport abîmé, écran étroit, thème sombre. Un relais local ajoutait le jeton.
- Essai complet avec un vrai worker (29/12/2026) : GQS (commit `6513659`) ajouté depuis la page, « En attente », « En cours »,
  puis « Publiable avec avertissements » sans rien toucher ; la page dit la même chose que le rapport JSON et le terminal
  (couverture 97,0 %, 6 054 lignes, 1 avertissement).

## Limites
- Une modification du rapport qui ne change pas le verdict (un pourcentage, une explication) ne se voit pas.
- Un rapport d'un ancien format n'a pas de détail dans la page ; il reste en JSON.
- La page ne sait pas à quelle étape en est une analyse (D54), et ne donne pas l'adresse du projet dans Sonar.
- Une demande en attente conseille `gqs process --watch`, mais `gqs` n'est pas une commande installée : à corriger avec
  l'affichage des étapes (W3d).

Depuis D66 (29/12/2026), la page montre les étapes d'une analyse en cours et donne la commande complète du worker : voir `W3d.md`.
