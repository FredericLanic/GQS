# G8c : le verdict par techno

Date : 21/12/2026 (fiche de départ, avant le code). Suite de G8b.

## Objectif
Que le verdict donne, en plus du dépôt entier, un contrôle par techno (java, typescript) : mesures Sonar par fichier,
seuils par techno (voir `decisions.md`, G8c).

## Point de départ : l'essai réel de G8b sur Ladybug (21/12/2026)
Premier essai réel du verdict, commit `23661ef` de Ladybug : verdict `publiable`, code de sortie 0, JSON écrit.
- Barrière « GQS » réussie, couverture 97,1 % (seuil 80 %), duplication 0 %, 0 bug, 0 vulnérabilité, notes A, A, A.
- 19 105 lignes (java 16 562, ts 2 543). L'essai plus tôt le même jour comptait 18 482 lignes : l'écart (+623, tout en
  Java) vient de Ladybug, pas de GQS.
- Une analyse dure environ 7 minutes (3 minutes pour le build et les tests de l'étape 4 du bac à sable).
- Le JSON a deux contrôles, tous deux de portée `global`.

## À faire dans cette étape
- Garder `scope` ouvert dans le JSON : `global` aujourd'hui, puis `java` et `ts`. Décider si ces nouveaux contrôles
  demandent un nouveau numéro `format`.
- Les valeurs du JSON (`PUBLISHABLE`, `PASSED`, `gate`, `coverage`) sont en anglais, l'écran est en français. C'est
  voulu (code en anglais) ; à écrire dans le README pour un futur lecteur.
- Dire dans le README que, pour la barrière, `actual` et `threshold` valent `null` et `detail` est vide : la barrière
  est réussie ou non, elle n'a pas de nombre. Un lecteur doit accepter ces `null`.
- Les mesures par fichier sont à **vérifier sur un vrai Sonar** avant d'écrire le code (comme en G7).

## Hors de cette étape (à faire dans un commit `[Nettoyage]` à part)
- Un Java trop ancien donne `UnsupportedClassVersionError`, peu clair. Un message « GQS demande Java 25 » aiderait.
  Constaté sur le poste de Frédéric : le `java` du `PATH` est un Java 21, il a fallu appeler le JDK 25 par son chemin.

## Limites connues (reprises de G8b)
- Rapport de couverture fabriqué par le dépôt analysé : parade (I08) pas encore faite.
- Un projet dont le `pom.xml` saute les tests sort « incertain », pas « publiable ».
