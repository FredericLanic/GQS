# W3d : suivre les étapes d'une analyse dans la page

Date : 29/12/2026. Ajout à W3 choisi par Frédéric (décision D66, qui ajuste D54).

## Objectif
Savoir où en est une analyse en cours sans regarder le terminal du worker.

## Ce qui a été fait
- La page d'une demande en cours montre les étapes commencées et leur durée : clone, dépendances (et première compilation), build et tests,
  Sonar, secrets, bibliothèques, code Java. Le rechargement toutes les 10 secondes ne change pas.
- `gqs process` note chaque étape dans la file (`StepNotes`, `StepJournal`, table `analysis_step`, schéma version 4). Seul un
  nom d'une liste fermée est écrit, jamais le log du dépôt analysé.
- Les étapes sont effacées quand la demande est prise, rendue ou supprimée.
- Depuis le 30/12/2026, elles restent après le résultat et se lisent sous les contrôles ; une étape restée sans fin s'affiche
  « durée inconnue ».
- Une demande en attente donne la commande complète du worker, pour le système de ce poste (`WorkerCommand`) ; le README aussi.
- Après l'essai réel (D71) : un build auquel il manquait une dépendance, son téléchargement et les essais suivants sont
  nommés comme tels.

## Vérifications
- Build complet (`mvnw -T 2 verify`, 29/12/2026, Windows) : réussi, 972 tests, 0 échec, 6 sautés ; seuils de couverture
  atteints.
- Relecture `gqs-reviewer` : aucun défaut bloquant ; ses remarques sont reprises.
- Vrais jars `gqs-web.jar` et `gqs.jar`, dans un navigateur, sur une file d'essai : un petit programme joue le worker (sans
  Docker ni Sonar) et note trois étapes. Page en cours, demande en attente avec la commande, écran étroit en thème sombre
  (colonne des durées corrigée après ce premier regard), puis demande rendue : « En attente », sans étapes.
- Build complet après D71 (`mvnw -T 2 verify` sur une copie du code, 30/12/2026, Windows) : réussi, 978 tests, 0 échec,
  6 sautés.
- Build complet avec la conservation des durées (`mvnw verify`, 30/12/2026, Windows) : réussi, 988 tests, 0 échec,
  6 sautés, seuils de couverture atteints.
- Essai réel du 30/12/2026 (`gqs process --watch`, Docker, Sonar) sur GQS : étapes suivies dans la page, verdict obtenu.
- Cet essai montrait encore les anciens libellés : les nouveaux (D71) n'étaient alors vus que par les tests.
- Second essai réel, le 30/12/2026, avec la conservation des durées (`develop` `d5d299e`, dans Chrome) : sur GQS, étapes
  suivies pendant l'analyse puis relues sous les contrôles et les mesures ; libellés « dépendance manquante », « 2e essai »
  et « 3e essai » vus. Une demande terminée avant le changement n'a pas de rubrique « Étapes ». Ni une étape restée sans
  fin ni une analyse en échec n'ont été essayées.
- Pas essayé : un `Ctrl+C` en plein build ; les tests le couvrent avec de faux outils.

## Limites
- Si la file n'a pas pu noter une étape, le libellé « dépendance manquante » ou le numéro de l'essai peuvent être faux.
- La page ne dit pas si une étape finie a réussi (le résultat le dira), sauf pour un build suivi d'un nouveau téléchargement.
- Entre deux étapes (création du bac à sable, copie des classes), aucune n'est « en cours ».
- Si la fin d'une étape n'a pas pu être notée mais que la suivante l'est, la durée affichée va jusqu'à la suivante.
- L'API ne donne pas les durées. Les demandes terminées avant la conservation des durées (PR 85) n'en ont pas.
- Si un autre programme garde la file verrouillée, chaque note attend une dizaine de secondes, puis l'analyse continue.
- Si l'heure du poste recule juste après la prise, la première étape peut ne pas être montrée.
- La commande affichée suppose `JAVA_HOME` sur un Java 25 et un terminal dans le dossier de GQS.
