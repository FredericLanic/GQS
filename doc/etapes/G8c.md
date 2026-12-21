# G8c : le verdict par techno

Date : 21/12/2026. Suite de G8b. Terminée côté code, essai réel sur Ladybug à refaire (voir « Vérifications »).

## Objectif
Que le verdict juge chaque techno (java, typescript) en plus du dépôt entier : une couverture globale élevée ne doit pas
cacher une techno mal testée (D37).

## Point de départ : l'essai réel de G8b sur Ladybug (21/12/2026)
Commit `23661ef` de Ladybug : verdict `publiable`, code de sortie 0, JSON écrit. Barrière « GQS » réussie, couverture
97,1 %, 0 bug, notes A, A, A, 19 105 lignes (java 16 562, ts 2 543). L'écart avec l'essai précédent (+623 lignes Java)
vient de Ladybug. Durée : environ 7 minutes.

## Ce qui a été fait
- **Vérification sur un vrai Sonar** (D40) : `api/measures/component_tree` donne, par fichier, le langage et les comptes de
  couverture. Les lignes de code par langage, additionnées, redonnent exactement `java 16 562` et `ts 2 543`. Les lignes
  seules donnent 98,4 % : Sonar compte aussi les conditions. Avec elles, la somme des fichiers vaut 97,11 %, comme Sonar.
- **`CoverageCounts`** (`gqs-core`) : lignes et conditions à couvrir, et non couvertes ; on additionne, on divise.
- **`QualityChecks`** : un contrôle de couverture par techno comptée par Sonar (`java`, `typescript`), même seuil de 80 %.
- **`SonarClient`** : lit les fichiers par pages de 500 (20 pages au plus) et somme les comptes par langage. Une lecture
  incomplète donne « non évalué », jamais une somme partielle.
- **Écran** : ligne « Par langage » (couverture de chaque langage mesuré).
- Le JSON ne change pas de format (1) : il a plus de contrôles, de portée `java` et `typescript`.
- README : les contrôles par techno, les `null` de la barrière, les valeurs du JSON en anglais.

## Vérifications
- `mvnw verify` complet, couverture de 80 % par classe tenue : 375 tests (core 132, adapters 178 dont 5 sautés, cli 65).
- Relecture par `gqs-reviewer` : somme partielle, limite de pages et lignes trop longues corrigées.
- **Pas d'essai réel** de `gqs analyse` avec ce changement : non vérifié. Seul le calcul a été comparé à Sonar, avec les
  données par fichier de Ladybug.

## Limites
- Un seuil unique de 80 % pour toutes les technos (I10).
- Au-delà de 10 000 fichiers, la couverture par techno n'est pas lue (techno « non évaluée »).
- Rapport de couverture fabriqué par le dépôt analysé : parade (I08) pas encore faite.
- Un projet dont le `pom.xml` saute les tests sort « incertain », pas « publiable ».
- Le message d'une techno non évaluée dit toujours « aucun rapport de couverture lu », même si la cause est un projet
  trop gros.

## Hors étape
- Un Java trop ancien donne `UnsupportedClassVersionError`, peu clair. Un message « GQS demande Java 25 » aiderait
  (commit `[Nettoyage]` à part).
