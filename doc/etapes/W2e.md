# W2e : le worker, `gqs process --watch`

Date : 29/12/2026. Dernière des cinq parties de W2 (décisions D58 et D62).

## Objectif
Un programme lancé à la main qui juge les demandes dès qu'elles arrivent, survit aux pannes et s'arrête par Ctrl+C.

## Ce qui a été fait
- `QueuePass` : un passage sur la file, sorti de `ProcessCommand`. Il sert à `gqs process` et au worker. Seul écart pour `gqs process` : une file
  qui n'a que des lignes illisibles, notées en échec, est maintenant dite vide.
- `QueueWatch` : la boucle. Elle regarde la file, prend le verrou pour un passage, le rend, attend.
- `WatchPauses` : 10 secondes sur une file vide ; après une panne, de 1 à 15 minutes, en doublant.
- `ExpectedFailures` : la liste des échecs prévus et leur message, sortie de `GqsCommand` pour servir aussi au worker.
- `AnalysisLock.ifFree` : distingue « verrou pris » du résultat du travail.
- `Interruption.happensWithin` : une attente qu'un Ctrl+C coupe.
- `DockerLeftovers` : supprime aussi les objets que ce programme a laissés. Sûr, car le ménage se fait entre deux
  analyses, sous le verrou.
- `SqliteProjectQueue.hasWaiting` : lecture seule.

## Vérifications
- Build complet (`mvnw verify`, 29/12/2026) : réussi, 841 tests, 0 échec, 6 sautés ; seuils de couverture atteints.
- Vrai `gqs.jar`, sans jeton Sonar : le worker le dit et s'arrête avec le code 1.
- Tests de la boucle : attente d'une demande avec le verrou libre, chaque sorte de panne, durée des attentes, verrou
  pris, Ctrl+C pendant une attente, pendant un clone et entre deux demandes, erreur imprévue, Sonar absent au lancement.
- Essai réel sous Windows (29/12/2026), avec le vrai `gqs.jar`, une file d'essai et le Sonar du poste :
  1. dépôt introuvable : échec noté, demande suivante prise ;
  2. demande ajoutée pendant l'attente : prise en 5 secondes ;
  3. Sonar arrêté pendant une analyse : panne annoncée, demande rendue, verrou libre, aucun reste dans Docker ; Sonar
     relancé, reprise après 1 minute, la demande jamais essayée d'abord (Ladybug, `publiable avec avertissements`) ;
  4. Ctrl+C pendant un build : arrêt avec le code 130, demande toujours en attente, aucune autre prise, aucun reste dans
     Docker ni dans les clones. Le programme a fini avant de rendre la demande : même effet (D54).
- Pas essayé : une vraie panne de Docker, deux pannes de suite, ni un worker sous Linux.

## Limites
- Pendant l'attente qui suit une panne, aucune demande n'est jugée, même nouvelle.
- Un jeton Sonar refusé après le lancement est traité comme une panne : le worker réessaie, en le disant à chaque fois.
- Le worker ne démarre pas tout seul avec le poste.
- La place disque d'un bac à sable n'est toujours pas limitée (à régler avant W5).
