# G7b : les contrôles de sécurité en plus de Sonar

Date : 22/12/2026. Étape en trois PR, une par outil (D14) : G7b-1 Gitleaks, G7b-2 Trivy, G7b-3 SpotBugs avec Find
Security Bugs. G7b-1 (Gitleaks), G7b-2 (Trivy), G7b-3 (SpotBugs) et G7b-4 (avertissements) sont fusionnées (PR 30 à 39) ; l'étape est terminée, essais réels du 25/12/2026 faits.

## Objectif
Sonar Community ne suffit pas pour la sécurité (essai G3). Le verdict doit aussi juger les secrets, les bibliothèques
vulnérables et les failles du code Java, chacun par un `QualityCheck` (G8a).

## Modèle à suivre : l'analyse Sonar (D28 à D31)
- Un conteneur de confiance, image fixée par empreinte, mise à jour à la main.
- Les sources d'origine viennent du clone figé, copiées sans `.git` dans un volume neuf (D29) ; le volume du build n'est
  monté qu'en lecture seule.
- Un réseau fermé : rien d'autre que ce dont l'outil a besoin.
- Aucun jeton dans ces conteneurs ; l'adaptateur est dans `gqs-adapters`, le contrôle dans `gqs-core` (qui ne dépend que
  du JDK).
- Le dépôt analysé est une donnée : ses fichiers sont lus avec méfiance, rien n'en est exécuté hors du bac à sable.

## Découpage
| PR | Outil | Lit | Contrôle |
|---|---|---|---|
| G7b-1 | Gitleaks | sources d'origine du clone | `global / secrets` : aucun secret trouvé |
| G7b-2 | Trivy | `pom.xml`, `package-lock.json` | `global / libraries` : aucune vulnérabilité critique ou haute |
| G7b-3 | SpotBugs + Find Security Bugs | classes du build, en lecture seule | `java / security` : aucun problème de sécurité |

Chaque PR : branche depuis `develop`, `gqs-reviewer` avant le `verify` complet, couverture de 80 % par classe,
documentation en commit `[Doc]` (README, cette fiche, `decisions.md`).

## Choix de Frédéric pour G7b-1 (22/12/2026)
1. Un secret trouvé : verdict **refusé**, ou seulement signalé ? (Proposé : refusé, comme une couverture sous 80 %.)
2. Où chercher : tout le dépôt, ou seulement `src/` ? (Proposé : tout le dépôt, car D2 juge tout le code ; un secret dans
   un fichier de configuration est le cas le plus courant.)
3. Gitleaks regarde l'historique Git ? (Proposé : non, le clone n'est pas copié avec `.git` ; une limite à écrire.)

## G7b-1 : ce qui a été fait (D42)
- `gqs-core` : port `SecretScanner`, `SecretFinding`, `SecretFindings` et le contrôle `SecretCheck` (`global / secrets`).
- `gqs-adapters`, paquet `gitleaks` : conteneur de confiance (image Gitleaks 8.30.1 fixée par empreinte, sans réseau,
  sans droit, sans jeton), copie des sources sans `.git`, `.gitleaks.toml` ni `.gitleaksignore`, rapport « règle, fichier,
  ligne » sans le secret, verdict tiré du code de sortie (0, 2, autre = panne).
- `gqs-cli` : le contrôle s'ajoute avant le verdict, ligne « Secrets : … » à l'écran, panne = « non évalué ».
- ArchUnit : Sonar et Gitleaks ne se connaissent pas ; Gitleaks ne voit pas le jeton Sonar.

## Vérifications
- `gqs-reviewer` : deux relectures, corrections faites (messages d'échec sans texte du dépôt ou de Docker, conteneur de
  copie durci, tests ajoutés).
- Essai à la main et test réel avec le vrai Gitleaks : un dépôt qui tente de cacher ses secrets (`.gitleaks.toml`,
  `.gitleaksignore`, `gitleaks:allow`) est refusé ; un dépôt propre donne le code 0.
- `mvnw verify` complet : 431 tests (core 139, adapters 205 dont 5 sautés, cli 87), couverture de 80 % par classe tenue.
- Essai réel sur Ladybug (22/12/2026, commit `745ca76`) : publiable, code 0, cinq contrôles verts, « Secrets : aucun trouvé », Gitleaks en 13 secondes.
- Pas vu en réel : un secret trouvé (seulement dans les tests avec le vrai Gitleaks).

## Nettoyage : le nombre de fichiers copiés
Le contrôle `secrets` dit combien de fichiers ont été copiés pour Gitleaks (« N fichiers copiés pour la recherche »,
à l'écran et dans le JSON). Une copie de zéro fichier, ou un nombre illisible, rend le contrôle « non évalué » : une
copie qui a échoué en silence ne passe plus pour un dépôt propre. Tests : 441 (core 142, adapters 210 dont 5 sautés,
cli 89), `verify` complet vert.

## Limites de G7b-1
- La liste d'oublis par défaut de Gitleaks laisse passer `node_modules`, `package-lock.json`, `yarn.lock`, `go.sum`,
  `pnpm-lock.yaml` et les images (essai du 22/12/2026).
- Archives, binaires et historique Git ne sont pas lus ; un secret au format inconnu n'est pas vu.
- Le nombre de fichiers copiés compte les lignes de `find` : un nom de fichier avec retour à la ligne le gonfle un peu. Les fichiers que Gitleaks laisse de côté sont comptés comme copiés.
- L'image n'est pas suivie par Dependabot : empreinte à mettre à jour à la main, avec un essai sur un faux secret.
- `AnalyseCommand` prenait 7 arguments : l'objet `SecurityScanners` l'a réglé en G7b-2.

## Choix de Frédéric pour G7b-2 (22/12/2026)
1. La base de vulnérabilités : **une étape à part** (un conteneur sans donnée du dépôt la télécharge dans un volume de GQS ;
   le scan tourne sans réseau). Écarté : un réseau limité pendant le scan, qui aurait donné un réseau au conteneur qui lit
   le dépôt inconnu et allongé la liste du proxy.
2. Ce que Trivy lit : **seulement les fichiers de dépendances des sources** (`pom.xml`, `package-lock.json`...). Écarté :
   lire les jars téléchargés. Essai du 22/12/2026 : il verrait les dépendances de dépendances (75 trouvailles contre 8 sur un
   faux projet), mais il faut une 2e base (Java DB, 1,5 Go sur disque), deux passes, et le dépôt Maven contient aussi les
   outils du build : `plexus-utils` 4.0.1 (HAUTE) vient de Maven lui-même et ferait refuser un projet propre.
3. Une faille haute ou critique : **verdict refusé**, sans exiger de correctif.

## G7b-2 : ce qui a été fait (D43)
- `gqs-core` : port `LibraryScanner`, `LibraryFinding`, `LibraryFindings` et le contrôle `LibraryCheck` (`global / libraries`).
- `gqs-adapters`, paquet `trivy` : mise à jour de la base (volume `gqs-trivy-cache`), puis scan sans réseau d'une copie neuve
  des sources, sans `.git`, `.trivyignore` ni `trivy.yaml` ; rapport « faille, bibliothèque, gravité » ; verdict tiré du code
  de sortie (0, 7, autre = panne).
- `gqs-adapters`, paquet `trusted` : `SourceCopy`, la copie des sources dans un volume neuf, partagée avec Gitleaks (le code
  était le même, avec un nom d'outil et un suffixe en plus).
- `gqs-cli` : l'objet `SecurityScanners` regroupe les contrôles de sécurité (règle l'idée I13) ; ligne « Bibliothèques : … » ;
  ArchUnit : Sonar, Gitleaks et Trivy ne se connaissent pas, et Docker ne dépend ni du bac à sable ni de la copie de confiance.

## Vérifications de G7b-2
- `gqs-reviewer` : relecture faite, remarques reprises (cycle de paquets, jar dans le dépôt, message d'échec de la base,
  exemples en double, `--cpus`, test sauté sans base).
- Essai à la main avec le vrai Trivy : hors réseau et base préchargée, 8 trouvailles en environ 1 seconde sur un faux projet
  (log4j-core 2.14.1, lodash 4.17.15) ; la base avait besoin de 1 Go de `/tmp` pour se télécharger (256 Mo ne suffisaient pas).
- Test réel (`TrivyRealDockerTest`) : un dépôt qui tente de cacher ses failles (`.trivyignore`, `trivy.yaml`, un jar de
  wrapper Maven) est refusé ; un dépôt propre passe.
- `mvnw verify` complet : 489 tests (core 150, adapters 240 dont 5 sautés, cli 99), couverture de 80 % par classe tenue.
- Essai réel sur Ladybug (22/12/2026, commit `a9b25fb`) : publiable, code 0, six contrôles verts, aucun secret (Gitleaks,
  10 s), aucune faille haute ou critique (Trivy, 22 s, base téléchargée au premier lancement), 1 813 fichiers copiés.
- Pas vu en réel : une faille trouvée (seulement dans les tests avec le vrai Trivy).

## Limites de G7b-2
- Les dépendances de dépendances Maven ne sont pas vues (seul le `pom.xml` du dépôt est lu) ; npm est vu en entier.
- Trivy lit tous les fichiers de dépendances qu'il connaît (`yarn.lock`, `go.mod`, `Gemfile.lock`...), pas seulement ceux de
  Maven et npm : une faille dans l'un d'eux refuse le dépôt.
- Un dépôt sans fichier de dépendances lisible (par exemple Gradle) passe : « N fichiers copiés » ne dit pas que Trivy a lu
  des dépendances.
- Le conteneur de mise à jour de la base est le seul de GQS qui a le réseau (ouvert) ; il n'a aucune donnée du dépôt, aucun
  jeton, aucun droit Linux, et seul son volume est en écriture.
- Une analyse à la fois : deux analyses en parallèle partagent le volume de la base, et l'une peut échouer (non évalué).
- L'image n'est pas suivie par Dependabot : empreinte à mettre à jour à la main, avec le test réel.
- La base fait 147 Mo à télécharger et 1,8 Go sur disque ; le premier essai de GQS la télécharge, les suivants ne la
  retéléchargent que si elle est périmée.
- Un secret ou une faille que l'outil ne connaît pas n'est pas vu : « aucune faille » ne veut pas dire « aucune faille ».

## Limites déjà connues
- Gitleaks ne voit que les secrets au format connu (G3), pas un mot de passe quelconque.
- Un rapport d'outil ne vient jamais du dépôt analysé : GQS lance l'outil lui-même (parade de I08 pour ces contrôles).

## Choix de Frédéric pour G7b-3 (22/12/2026)
Essai à la main avant de choisir : SpotBugs 4.10.5 avec Find Security Bugs 1.14.0 tourne sans réseau ; il trouve en 4 secondes
l'injection SQL, l'injection de commande et le hasard prévisible d'un faux projet. Sur les classes de GQS lui-même (avec le
`.m2` comme bibliothèques), environ 1 minute et 2 alertes de sécurité de priorité moyenne, des fausses alertes.
1. Le seuil : **haute et moyenne** (catégorie sécurité seulement). Conséquence assumée : GQS serait refusé s'il s'analysait
   lui-même (une injection de commande sur l'appel à Docker, voulue, et une expression régulière).
2. L'outil : une **image construite à la main** (`infra/spotbugs`), comme `gqs-maven`. Écarté : un conteneur avec réseau qui
   télécharge les jars avant chaque analyse (un deuxième conteneur avec réseau, versions moins fixées).

## G7b-3 : ce qui a été fait (D44)
- `infra/spotbugs` : `Dockerfile` et `pom.xml` (SpotBugs 4.10.5, greffon Find Security Bugs 1.14.0 contrôlé par SHA-256, Java
  21 LTS) ; la CI construit l'image avant le `verify`.
- `gqs-core` : port `CodeSecurityScanner`, `CodeFinding`, `CodeFindings` et le contrôle `CodeSecurityCheck` (`java / security`).
- `gqs-adapters`, paquet `spotbugs` : conteneur sans réseau, sans droit, sans les sources ni jeton, qui lit en lecture seule le
  volume du build (`target/classes` et `.m2`), filtre de catégorie sécurité écrit par GQS, un seul lancement de SpotBugs ;
  rapport réduit à ses lignes utiles, lu ligne à ligne (type, classe, ligne, nombre de classes lues) ; image absente : message
  avec la commande pour la construire.
- `gqs-cli` : ligne « Code Java : … » ; les trois recherches de sécurité passent par une seule méthode (reste de la
  duplication notée par le reviewer de G7b-2) ; ArchUnit : SpotBugs et les autres outils ne se connaissent pas.

## Vérifications de G7b-3
- `gqs-reviewer` : relecture faite, remarques reprises (test sans assertion, en-tête du Dockerfile, version du plugin Maven,
  un seul lancement de SpotBugs, échec de l'image visible en CI).
- Test réel avec le vrai SpotBugs et un vrai Docker : une classe compilée avec injection SQL et injection de commande est
  trouvée (alertes de style ignorées), une classe saine passe et compte pour 1, un build sans classes en lit zéro.
- `mvnw verify` complet : 533 tests (core 158, adapters 268 dont 5 sautés, cli 107), couverture de 80 % par classe tenue.
- Pas vu : l'essai réel de `gqs analyse` sur Ladybug avec ce contrôle (le temps de SpotBugs sur un vrai projet et son verdict).

## Limites de G7b-3
- Seuls les projets Maven Java sont vus ; le TypeScript reste à Sonar.
- Des fausses alertes refusent à tort, et il n'y a pas de liste d'oublis : le dépôt inconnu ne règle pas l'outil.
- Une analyse à la fois ; une image à construire à la main (pas suivie par Dependabot : versions et empreinte à mettre à jour
  avec un essai sur un code connu pour ses problèmes).
- Les classes du build sont celles du dépôt : un build qui ne compile pas tout (modules ignorés) laisse des classes non lues.
- Java 25 dans SpotBugs : confirmé par l'essai du 25/12/2026 (classes Java 25 lues, 11 s sur GQS).

## Correction trouvée par l'essai sur GQS (22/12/2026)
Essai de `gqs analyse` sur GQS lui-même : l'étape 1 du bac à sable (`mvn clean verify -DskipTests`, avec réseau) échouait.
Les tests sont sautés, mais le contrôle de couverture JaCoCo de GQS, lié à `verify`, voyait 0 % et refusait : « préparation
impossible ». Tout projet qui impose un seuil de couverture à `verify` aurait été arrêté à tort. L'étape 1 ajoute maintenant
`-Djacoco.skip=true` ; l'étape 2 (build et tests, hors ligne) garde son contrôle. Essai réel dans le conteneur
`gqs-maven:25` : étape 1 verte, puis un rattrapage de fichier (lanceur JUnit) et l'étape 2 passe avec les 533 tests et les
contrôles de couverture. Limite : c'est une propriété de JaCoCo ; un autre outil de couverture lié à `verify` aurait le même
défaut. Autre piège rencontré : l'image `gqs-maven:25` n'est pas téléchargée (elle se construit à la main, comme `:17` et
`:21`, voir le README).


## G7b-4 : verdict avec avertissements (D45)
Les essais du 22 et du 25/12/2026 ont montré que « haute et moyenne » refusait à tort : Ladybug (12 moyennes, 0 haute) et GQS
lui-même (2 moyennes : l'appel à Docker, voulu, et une expression régulière ; 0 haute) étaient refusés. Choix de Frédéric : seul
le niveau **haute** refuse ; les moyennes sont des **avertissements**, avec un nouveau verdict « publiable avec avertissements ».
- Cœur : `CheckStatus.WARNING`, `Verdict.PUBLISHABLE_WITH_WARNINGS` (code de sortie 0), `Judgement.warnings()` ; ordre : échec,
  puis mesure manquante, puis avertissement.
- `CodeFindings` compte les alertes hautes et moyennes ; `SpotBugsReport` les compte sur toutes les lignes lues, et garde 50
  exemples par priorité (une haute ne se perd pas parmi des moyennes). Priorité illisible : comptée haute.
- Écran : « Verdict : publiable avec avertissements » puis une ligne « avertissement » par contrôle ; JSON : format 2.
- Limites : une alerte moyenne vraie ne refuse plus ; elle est seulement signalée. Seul `java / security` peut avertir. Un rapport
  coupé au début peut faire passer des moyennes pour hautes (côté prudent, texte trop affirmatif).

## Essais réels du 25/12/2026 et clôture de G7b
Essais de `gqs analyse` avec les sept contrôles :
- GQS (commit `f7d3fb9`) : publiable avec avertissements, code 0, couverture 96,6 %, 3 682 lignes, secrets et bibliothèques
  verts, un avertissement `COMMAND_INJECTION` sur `ProcessDockerCli:53` (l'appel à Docker, voulu). Avant D45, GQS était refusé
  (6 faux positifs Gitleaks `curl-auth-user`, puis 2 alertes moyennes de SpotBugs).
- Ladybug (commit `584bbf1`) : publiable avec avertissements, code 0, couverture 97,2 % (java 97,0 %, ts 98,8 %), 19 771 lignes,
  12 avertissements SpotBugs de priorité moyenne (avant D45 : refusé). JSON de référence dans les essais locaux.
- SpotBugs a lu des classes Java 25 : le doute de D44 est levé.

PR de la série : 34 (G7b-3), 35 (préparation du bac à sable : JaCoCo sauté à l'étape 1), 36 (G7b-4), 37 (workflows :
en-têtes `Authorization` au lieu de `curl -u`), 38 (`[Nettoyage]` `GitRef` sans expression régulière), 39 (`[Nettoyage]`
détail SpotBugs complet et `[Correction]` du test du bac à sable `DockerSandboxRealDockerTest` stabilisé avec `2>&1`).
Dernier commit de `develop` : `9b01b4b`.

`mvnw verify` complet : 555 tests (core 177, adapters 270 dont 5 sautés, cli 108), couverture de 80 % par classe tenue dans
les trois modules ; mesuré le 25/12/2026 sur la branche de la PR 39 avant sa dernière ligne de test, non remesuré sur
`develop` fusionné.

Pas vu : une faille Trivy trouvée de bout en bout sur un dépôt réel. Suite : G9 (file d'attente).
