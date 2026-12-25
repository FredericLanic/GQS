# Décisions de GQS

Décisions prises par Frédéric le 20/12/2026, à partir de l'audit de Ladybug (`audit/ladybug-audit.md`).

## Vision

- On donne l'URL d'un dépôt GitHub. GQS clone un commit figé (SHA), lance le build et tous les tests
  dans un bac à sable, fait analyser le code par SonarQube et les autres scanners, puis rend un verdict JSON.
- D'abord en ligne de commande sur un poste avec Docker, puis **accessible par le web**.
- Une **file d'attente** de projets, traités **un par un**, sans urgence.
- Sonar n'est qu'une brique : il analyse le code et rassemble la couverture, mais ne lance ni les tests,
  ni l'application. Les autres contrôles (dépendances, images, application en marche) viennent en plus.

## Décisions

| # | Sujet | Décision |
|---|---|---|
| D1 | Hébergement de Sonar | SonarQube Community Build, en Docker local, avec PostgreSQL |
| D2 | Seuils | Sur **tout le code** : notes A en fiabilité et en sécurité, moins de 3 % de lignes dupliquées, couverture ≥ 70 % pour commencer (à revoir après l'essai sur Ladybug) |
| D3 | Points sensibles (« hotspots ») | Avertissements dans le rapport, non bloquants |
| D4 | Langage | Java 25 (LTS, choisi le 20/12 à la place de Java 21) : un cœur « verdict » indépendant de Sonar, Sonar branché comme adaptateur |
| D5 | Règles de travail | Celles de Ladybug : une branche par étape depuis `develop`, diff avant commit, PR vers `develop` en merge commit, couverture ≥ 80 % par classe modifiée, Sonar sur chaque PR (à partir de G4) |
| D6 | Dépôts analysés | Publics d'abord ; privés plus tard (jeton GitHub) |
| D7 | Configuration du projet analysé | Conventions par défaut, plus un fichier `gqs.yml` facultatif (précisé par D24) |
| D8 | Où tourne l'outil | Sur le PC, avec Docker, pour commencer |
| D9 | Passage au web | Seulement quand G1 à G9 sont solides |
| D10 | Connexion au site web | Comptes GQS : mot de passe (empreinte Argon2) + **TOTP obligatoire**, codes de secours ; passkeys peut-être plus tard |
| D11 | Licence | **AGPL v3** : qui fait tourner une version modifiée de GQS en service web doit en publier le code. En-tête dans chaque fichier de code, texte complet dans `LICENSE` |
| D12 | Dépôt | GitHub **public** `FredericLanic/GQS`, branche par défaut `develop` : Actions, SonarCloud et CodeQL gratuits |
| D13 | Documentation | Chaque PR contient sa documentation, dans un commit `[Doc]` : README, fiche `doc/etapes/Gx.md` (objectif, ce qui a été fait, vérifications, décisions) et dashboard à jour |
| D14 | Contrôles d'un projet analysé | SonarQube Community (qualité, duplication, couverture), **SpotBugs + Find Security Bugs** (sécurité Java), **Trivy** (bibliothèques), **Gitleaks** (jetons et clés connus). Semgrep écarté pour l'instant (essai G3) |
| D15 | Codes de sortie | 0 réussite, 1 échec de l'analyse, 2 commande mal écrite (adresse refusée comprise) |
| D16 | Tests de mutation (PIT) | Sortis de G4 : à ajouter dans une petite étape à part |
| D17 | Réseau du bac à sable | Préparation sur un réseau fermé, avec pour seule sortie un proxy (Squid) limité à Maven Central, au registre npm et à nodejs.org ; build et tests sans réseau |
| D18 | Java des projets analysés | Java 21 seul pour G5 ; G6 choisit selon le projet (D22) |
| D19 | Cache Maven | Aucun cache partagé entre deux analyses : un dépôt piégé pourrait fausser le verdict suivant |
| D20 | Limites d'une étape | 4 Go, 4 processeurs, 1 024 processus, 20 minutes |
| D21 | Build ou tests en échec | Code de sortie 1, avec les 40 dernières lignes du journal |
| D22 | Java du projet analysé | Trois images, Java 17, 21 et 25 (versions à support long). Le projet est construit avec la première qui suffit : 17 ou moins → 17, 18 à 21 → 21, 22 à 25 → 25 ; au-delà de 25, refus. Ordre : `gqs.yml`, puis `pom.xml` (le plus haut des modules), puis 21 par défaut |
| D23 | Détection du projet | Seulement par lecture de fichiers, sans rien exécuter. Seul Maven est pris en charge (Gradle et Node : refus, code 1). Limites : un parent hors du dépôt et les profils Maven ne sont pas lus ; `gqs.yml` corrige |
| D24 | `gqs.yml` (précise D7) | Deux réglages : `java` et `maven.profiles`. **Pas de commande de test libre** : un dépôt jugé pourrait écrire `true` et « réussir ». Toute autre clé est refusée. Démarrage et port : quand un contrôle de l'application en marche en aura besoin |
| D25 | Lecture des fichiers du dépôt | `pom.xml` et `gqs.yml` viennent d'un inconnu : pas de lien symbolique, pas de chemin hors du clone, 1 Mio au plus, XML sans déclaration de type, YAML sans alias, messages sans recopie du fichier |
| D26 | Java : seulement des versions à support long (LTS) | GQS et les images du bac à sable n'utilisent que des Java LTS : 17, 21 et 25 aujourd'hui, 29 à sa sortie. Un Java non LTS n'est jamais installé ; un projet qui en demande un plus récent que le dernier LTS est refusé. Dependabot ne suit pas `infra/sandbox` : il y remplaçait les trois Java par le 27. Les empreintes des images de base se mettent à jour à la main, avec le rappel `infra/sandbox/verifier-images`, lancé chaque lundi par le workflow `images.yml` |
| D27 | CI : build plus rapide, sans perdre de tests | Build saute les PR qui ne changent que `*.md` ou `.claude/` (le push sur `develop` reste complet). Les images du bac à sable (Java 17, 21, proxy) sont gardées en cache d'une exécution à l'autre. Un échec dû à un 429 de Maven Central est relancé **une fois** ; tout autre échec reste un échec. Les tests ne sont jamais sélectionnés par fichier modifié : la couverture de 80 % par classe se mesure sur l'ensemble, et le bac à sable garde volontairement son absence de cache Maven |
| D28 | Analyse Sonar (G7) | `sonar-scanner` en ligne de commande dans un **conteneur de confiance** : image officielle `sonarsource/sonar-scanner-cli` fixée par empreinte (Java 21 LTS, D26), à mettre à jour à la main avec la version de SonarQube. Jamais `sonar-maven-plugin` : il exécuterait le `pom.xml` du dépôt jugé avec le jeton. Toutes les propriétés sont données par `-D` (elles passent avant tout fichier du dépôt) et `project.settings` pointe un fichier vide |
| D29 | Ce que le scanner lit | Les **sources d'origine** viennent du clone figé, copiées dans un volume neuf sans `.git` ni `sonar-project.properties` de la racine : un build piégé peut changer ses propres sources, pas ce que Sonar voit. Le volume du build n'apporte que les classes, les bibliothèques et les rapports JaCoCo, monté **en lecture seule**. Pas d'historique Git : D2 juge tout le code. Seuls `src/main/java` et `src/test/java` sont analysés (`sonar.inclusions`) : l'essai sur Ladybug a montré que le TypeScript et le code de référence de `doc/`, que le dépôt exclut lui-même, faisaient baisser la couverture et ajoutaient des défauts. Le TypeScript des modules web a été ajouté ensuite, avec ses propres règles (D33 à D35) |
| D30 | Jeton Sonar | Compte technique `gqs-analyse` créé par `creer-compte-gqs` (droits « Exécuter les analyses » et « Créer des projets », pas administrateur). GQS lit son jeton dans la variable `GQS_SONAR_TOKEN` ; le jeton administrateur de `infra/sonar/.env` ne lui est **jamais** donné. Le jeton ne passe que par l'environnement du processus `docker` (`--env SONAR_TOKEN` sans valeur), jamais dans un argument. Règle ArchUnit : le bac à sable, Docker et Maven ne dépendent pas du paquet Sonar |
| D31 | Réseau et projets Sonar | Le conteneur de confiance rejoint un réseau Docker interne `gqs-sonar_scan` où seul SonarQube est présent (ni PostgreSQL, ni internet, ni le poste). Un projet Sonar par dépôt (`gqs:auteur:depot`, en minuscules), version = SHA ; les analyses se suivent une à une. Le calcul est reconnu par l'identifiant de tâche, pas par une date (les horloges peuvent différer) |
| D32 | Couverture et barrière en G7 | Sans rapport JaCoCo, `gqs analyse` écrit « couverture absente » : la barrière ne la voit pas (G8 la refusera). GQS n'ajoute pas JaCoCo au build (petite étape à part). Une barrière refusée est affichée, avec ses conditions, mais ne change pas le code de sortie : il viendra du verdict (G8, D15) |
| D33 | TypeScript : quoi et où | Un **module web** est un module Maven (lu par `PomReader`) qui contient `package.json` et `tsconfig.json` ; seule leur présence compte, ni l'un ni l'autre n'est lu. Sont analysés `src/**/*.ts` et `*.tsx` de ces modules ; les tests sont `*.test.ts`, `*.spec.ts`, `__tests__/**` et `testing/**`. Le nom du dossier passe par `ProjectDescription` (caractères sûrs, jamais `..`) car il finit dans les propriétés du scanner |
| D34 | TypeScript : Node et tsconfig | Seul le Node de l'image du scanner est lancé (`sonar.nodejs.executable`) : le Node du build ne l'est jamais. GQS écrit son propre `tsconfig` (`sonar.typescript.tsconfigPaths`) : celui du dépôt, avec ses `extends` et `paths`, n'est pas lu. `node_modules` n'est pas monté (analyse un peu moins précise, à mesurer avant de changer) |
| D35 | TypeScript : couverture | La préparation du scanner (sans réseau) lit `coverage/lcov.info` et `target/coverage/lcov.info` de chaque module web dans le volume du build, en lecture seule, coupe à 8 Mio, retire les fichiers au chemin absolu ou qui sort du dépôt, et préfixe chaque chemin du dossier du module. Le rapport vient du build d'un inconnu : il se lit, il ne se croit pas (G8) |
| D36 | Rapport : langages | `gqs analyse` écrit les langages que Sonar a réellement comptés : `Code : 15354 lignes (java 13254, ts 2100)`. Un TypeScript non reconnu ne se cache plus derrière une note |
| D37 | Verdict (G8a) | Trois états : `PUBLISHABLE` (tous les contrôles faits et réussis), `REJECTED` (au moins un échec), `UNCERTAIN` (aucun échec mais une mesure manque, ou aucun contrôle). Code de sortie : 0 pour `PUBLISHABLE`, 1 sinon (D15). Chaque contrôle a une portée (`global`, `java`, `typescript`) : un échec dans une techno refuse tout le dépôt, une couverture globale élevée ne cache pas une techno mal testée. Une couverture absente n'est jamais zéro : elle n'est pas évaluée. Le verdict se déduit des contrôles, il ne peut pas les contredire. Le JSON et le branchement dans `gqs analyse` viennent en G8b |
| D38 | Verdict JSON (G8b) | `gqs analyse` écrit le verdict après le rapport et sort avec son code (0 publiable, 1 sinon) : une barrière refusée, une couverture trop basse ou absente change donc le code de sortie (fin de D32). Deux contrôles sur le dépôt entier : la barrière « GQS » et la couverture (au moins 80 %, comme CLAUDE.md). Option `--json <fichier>` : JSON numéroté (`format` 1) avec dépôt, commit, verdict, code de sortie, contrôles et mesures globales ; une valeur absente est `null`, jamais zéro ; un fichier demandé et non écrit est un échec. L'écriture est dans `gqs-adapters` (Jackson), le cœur ne connaît pas JSON |
| D39 | Contrôles : nombres et seuils | `CheckResult` garde des nombres (`OptionalDouble`) et une explication courte, pas du texte formaté : l'affichage et le JSON mettent en forme. Mêmes seuils pour toutes les technos au départ ; des seuils par techno viendront si le besoin apparaît (I10). Le détail par techno demande des mesures Sonar par fichier, à vérifier sur un vrai Sonar : étape suivante, pas G8b |
| D40 | Verdict par techno (G8c) | Un contrôle de couverture par techno que Sonar a comptée : `java` et `typescript` (clés Sonar `java` et `ts`), au même seuil de 80 % que le global (I10 : des seuils par techno viendront si le besoin apparaît). La couverture d'une techno est lue **fichier par fichier** (`api/measures/component_tree`, fichiers seulement, 500 par page) et recalculée comme Sonar : (lignes + conditions à couvrir − non couvertes) / (lignes + conditions à couvrir), les comptes sont additionnés, jamais les pourcentages ; vérifié sur Ladybug : 97,11 % contre 97,1 % de Sonar (java 96,9 %, ts 98,8 %). Une techno sans comptes, ou une lecture incomplète (page manquante, plus de 20 pages car Sonar plafonne ses listes à 10 000 résultats, limite connue mais non vérifiée ici), est « non évaluée » : une somme partielle n'est jamais jugée. La clé de langage (`[a-z0-9]{1,20}`) et les comptes (entiers de 9 chiffres au plus) viennent d'un dépôt inconnu : ils sont validés, et des comptes impossibles font échouer l'analyse (« mesures inattendues »). Le format JSON reste 1 : seuls des contrôles s'ajoutent |
| D41 | Java trop ancien | Le jar a pour `Main-Class` `Launcher`, recompilée pour Java 8 (2e exécution du compilateur dans `gqs-cli`) : un Java ancien peut la charger, lire `java.specification.version` et dire « GQS demande Java 25 » (code 1) au lieu de `UnsupportedClassVersionError`, qui survenait avant tout code de GQS. `Launcher` appelle ensuite `GqsCommand.main`. Un test garde la version 52 du fichier `Launcher.class`. Écarté : un lanceur `gqs.ps1`/`gqs.sh`, que la commande `java -jar` documentée contourne. Le numéro 25 est écrit à deux endroits (`Launcher` et `maven.compiler.release`) |
| D42 | Recherche de secrets (G7b-1) | Gitleaks 8.30.1 cherche les jetons et clés dans les sources d'origine du clone figé, dans un conteneur de confiance : image fixée par empreinte, copie des sources sans `.git`, sans réseau, utilisateur 1000, sans droit Linux, système en lecture seule, sans jeton. Choix de Frédéric : un secret trouvé **refuse** le verdict (contrôle `global / secrets`), tout le dépôt est cherché, l'historique Git ne l'est pas. Le verdict vient du **code de sortie** (0 aucun, 2 secret, autre = panne : contrôle « non évalué », verdict incertain), jamais du texte. Le dépôt ne règle pas l'outil : son `.gitleaks.toml`, son `.gitleaksignore` et les commentaires `gitleaks:allow` sont ignorés. `--redact` et un gabarit « règle, fichier, ligne » : la valeur du secret n'est jamais lue ni affichée. Les noms de fichiers du dépôt sont filtrés avant affichage ; le nombre de fichiers copiés pour la recherche est écrit par la préparation (seul texte repris du conteneur : un entier de 9 chiffres au plus), affiché et mis dans le JSON ; zéro fichier copié, ou un nombre illisible, rend le contrôle « non évalué » (une copie vide ne prouve pas « aucun secret ») ; les messages d'échec ne reprennent pas le texte de Docker. Limites : la liste d'oublis par défaut de Gitleaks laisse passer `node_modules`, les fichiers de verrouillage (`package-lock.json`, `yarn.lock`, `go.sum`, `pnpm-lock.yaml`) et les images (essai du 22/12/2026) ; les archives et les binaires ne sont pas lus ; l'historique Git non plus ; un secret au format inconnu n'est pas vu ; le nombre de fichiers copiés compte les lignes de `find` : un nom de fichier avec retour à la ligne le gonfle un peu. L'image n'est pas suivie par Dependabot : empreinte à mettre à jour à la main, avec un essai sur un faux secret (`GitleaksRealDockerTest`) |
| D43 | Bibliothèques vulnérables (G7b-2) | Trivy 0.77.0 (image fixée par empreinte) cherche les failles de gravité haute ou critique, même sans correctif connu, dans les fichiers de dépendances des sources d'origine du clone figé ; une faille **refuse** le verdict (choix de Frédéric : contrôle `global / libraries`). Deux temps : un conteneur sans aucune donnée du dépôt met à jour la base dans le volume `gqs-trivy-cache` (c'est le seul conteneur de GQS qui a le réseau, sans jeton ni droit Linux, système en lecture seule) ; puis Trivy lit une copie neuve des sources, sans réseau, base en lecture seule. Le `.trivyignore` et le `trivy.yaml` du dépôt sont ignorés. Le verdict vient du code de sortie (0, 7, autre = panne = non évalué) ; le rapport ne porte que la faille, la bibliothèque et la gravité. Base impossible à mettre à jour, zéro fichier copié ou nombre illisible : non évalué. Limites : Trivy ne lit que les fichiers de dépendances des sources, donc les dépendances de dépendances Maven ne sont pas vues (choix de Frédéric : pas de lecture des jars, qui demanderait une 2e base de 1,5 Go et verrait aussi les outils du build, par exemple plexus-utils, donc des refus à tort) ; npm est vu en entier par `package-lock.json` ; Trivy lit aussi les autres fichiers qu'il connaît (`yarn.lock`, `go.mod`, etc.) ; une analyse à la fois (le volume de la base est partagé) ; la base fait 147 Mo à télécharger et 1,8 Go sur disque ; l'image n'est pas suivie par Dependabot. Format JSON 1 à l'époque (2 depuis D45) |
| D44 | Sécurité du code Java (G7b-3, seuil changé par D45) | SpotBugs 4.10.5 avec Find Security Bugs 1.14.0 cherche les problèmes de sécurité dans les classes compilées par le build ; un problème de priorité **haute ou moyenne** de la catégorie sécurité **refuse** le verdict (choix de Frédéric : contrôle `java / security`). Les autres catégories (style, mauvaises pratiques) sont ignorées. Un conteneur de confiance sans réseau, utilisateur 1000, sans droit Linux, système en lecture seule, **sans les sources ni jeton**, ne voit que le volume du build en lecture seule : les dossiers `target/classes` (pas les tests) et les bibliothèques que le build a téléchargées. Choix de Frédéric : l'image `gqs-spotbugs:4.10.5-1.14.0` est **construite à la main** depuis `infra/spotbugs` (versions fixées, greffon contrôlé par SHA-256, jars de SpotBugs par Maven Central) ; GQS ne télécharge rien pendant l'analyse, et dit comment la construire si elle manque ; la CI la construit. Le script du conteneur est constant (aucune valeur du dépôt) ; le filtre est écrit par GQS, aucun réglage du dépôt n'est lu. Le rapport est lu ligne à ligne, sans lecteur XML, avec des expressions strictes ; le résumé donne le nombre de classes lues et de problèmes. Zéro classe lue, code de sortie autre que 0, délai dépassé, image absente : contrôle « non évalué ». Limites : seuls les projets Maven Java sont vus (le TypeScript reste à Sonar) ; avec « haute et moyenne », des fausses alertes refusent à tort (GQS lui-même serait refusé : une injection de commande sur l'appel à Docker, voulue, et une expression régulière) ; pas de liste d'oublis (on ne lit pas les réglages d'un dépôt inconnu) ; une analyse à la fois ; l'image n'est pas suivie par Dependabot ; Java 25 dans SpotBugs : confirmé par l'essai du 25/12/2026 (classes Java 25 lues, 11 s sur GQS). Format JSON 1 à l'époque (2 depuis D45) |
| D45 | Verdict avec avertissements (G7b-4) | Après les essais sur Ladybug (12 alertes moyennes, 0 haute) et sur GQS (2 moyennes, 0 haute), toutes des fausses alertes ou des choix voulus, Frédéric change le seuil de D44 : seul un problème de priorité **haute** refuse le verdict ; les problèmes de priorité **moyenne** deviennent des **avertissements**. Quatrième verdict : `PUBLISHABLE_WITH_WARNINGS` (« publiable avec avertissements », code de sortie 0), nouvel état de contrôle `WARNING` (réussi, à relire). Priorité du verdict : un échec refuse, puis une mesure manquante rend incertain, puis un avertissement ; un avertissement ne cache donc jamais un échec ni un manque. Le détail du contrôle liste les alertes à relire (tous les exemples gardés, jusqu'à 50 par priorité, puis « et N de plus » ; le total par priorité vient du comptage complet du rapport de SpotBugs ; essai Ladybug du 25/12/2026 : les 12 alertes sont listées). Un problème que le résumé de SpotBugs compte mais dont la priorité n'est pas lisible passe pour haute : dans le doute, on refuse. Seul `java / security` peut avertir pour l'instant ; Gitleaks et Trivy restent stricts. JSON : le numéro de format passe à **2** (nouvelle valeur de verdict et d'état). Limites : une vraie alerte moyenne n'arrête plus le verdict, elle est seulement signalée ; si le rapport de SpotBugs est coupé au début, les problèmes que le résumé compte sans qu'on lise leur priorité passent pour hauts : le texte dit alors « haute » alors qu'on ne sait pas (cas rare, côté prudent) |
| D46 | File d'attente (G9a) | SQLite dans `~/.gqs/queue.db`, schéma tenu par Flyway, derrière le port `ProjectQueue` du cœur. Choix de Frédéric : G9 en trois parties (G9a la file et `gqs ajoute`, G9b `gqs traite`, G9c les dettes) ; `traite` videra la file puis s'arrêtera ; son code de sortie sera 0 si tous les projets ont été traités, même refusés, 1 en cas de panne ; le commit sera figé au traitement, pas à l'ajout ; une même demande (dépôt sans tenir compte de la casse, et référence) déjà en attente n'est pas ajoutée deux fois ; le verdict JSON sera gardé dans la base. Le propriétaire et le nom sont enregistrés à part ; G9b devra reconstruire l'adresse et la repasser par `RepositoryUrl.parse` avant de cloner. SQLite extrait son code natif dans `~/.gqs`, pas dans le dossier temporaire du système. Le jar déclare `Enable-Native-Access` (SQLite charge du code natif, Java 25 avertit sinon). La base est lue une première fois avant Flyway : en échouant, Flyway garde le fichier ouvert |

## Limites connues
- **Place disque d'un bac à sable** : pas limitée.
- **Ctrl+C pendant le clone** : le dossier partiel peut rester, Git écrivant encore dedans.
- **Taille d'un dépôt cloné** : pas limitée. Le clone a lieu avant et hors du bac à sable ; à traiter avec la file d'attente (G9), avant toute ouverture sur le web.

- **Rapports du build** : classes et `jacoco.xml` viennent du build d'un inconnu. Un dépôt piégé peut fabriquer un rapport à 100 % ; G7 ne peut pas l'empêcher (à regarder en G8).
- **Commentaires `NOSONAR` et `@SuppressWarnings`** : Sonar les respecte, un dépôt peut ainsi cacher des défauts.
- **Défaut du scanner** : l'analyse de fichiers piégés pourrait, en théorie, lire le jeton du conteneur. Réduit par un compte sans administration, un réseau limité à Sonar et un jeton révocable ; pas supprimé.
- **Projets de Sonar** : jamais supprimés, la place disque de Sonar grandit (à traiter avec G9).
- **Liens symboliques et `sonar-project.properties` des sous-dossiers** : non retirés de la copie (l'image du scanner n'a pas `find`) ; le clone de GQS n'a pas de lien symbolique, et ces fichiers ne sont jamais lus.
- **TypeScript** : `lcov.info` falsifiable, `node_modules` non monté, chemins de couverture cherchés seulement dans `coverage/` et `target/coverage/`, dossier de module au nom peu sûr laissé de côté, TypeScript hors module Maven non jugé (voir `doc/etapes/G7-typescript.md`).
## Leçons
- JGit : un 401 sans en-tête `WWW-Authenticate` donne « authentication not supported » et non « Authentication is required ». Un faux serveur de test doit envoyer cet en-tête, comme GitHub.
- JGit : `resolve("x^{commit}")` sur une étiquette qui désigne un arbre lève une exception, au lieu de renvoyer `null`.
- Le jar de JGit est signé : dans un jar unique, ses signatures sont à retirer, sinon `java -jar` échoue alors que
  `mvn verify` réussit. Le jar produit se vérifie en le lançant.
- Windows refuse de supprimer un fichier en lecture seule (les fichiers de Git), Linux non : le code propre à Windows
  doit rester couvert à 80 % sur la CI, qui tourne sous Linux.

- Sous Docker Desktop, un conteneur qui a le réseau atteint les services du poste, même liés à `127.0.0.1`
  (`host.docker.internal`). D'où le réseau fermé et son proxy.
- `docker rm` garde les volumes anonymes que déclare une image : ajouter `--volumes`.
- Sous Windows, Java ne protège pas les guillemets contenus dans un argument : GQS le fait pour `docker`.
- Depuis Java 19, picocli écrit en UTF-8 : lui donner l'encodage du terminal (`stdout.encoding`).
- Maven hors ligne : la préparation doit lancer `clean` ; le moteur de tests (`surefire-junit-platform`) n'est
  téléchargé que si un test tourne.
- `dependency:get` ignore le proxy de `settings.xml` ; `dependency:resolve` sur un `pom.xml` jetable le suit.
- Le Node que télécharge un build demande `libatomic1`, absent de l'image Maven.

- Un `pom.xml` ou un `gqs.yml` peut être un lien symbolique vers un fichier du poste : la lecture refuse les liens.
- SnakeYAML Engine lit `java: 1.8` comme un nombre décimal, et `java: "1.8"` comme du texte : les deux sont acceptés.
- Un projet Maven sans test (ou dont le `pom.xml` saute les tests) « réussit » : seul le seuil de couverture (G7, G8) le verra.
- L'image `sonar-scanner-cli` (Amazon Linux) n'a pas `find`, et son script d'entrée transforme `SONAR_TOKEN` en `-Dsonar.token=…` pour le seul scanner. Seul un essai avec le vrai scanner l'a montré : les tests avec `alpine` ne suffisent pas.
- BusyBox (`alpine`) n'a pas `find -printf` : écrire les tests avec `stat`.
- Sous Windows, `println` écrit `\r\n` : un test ne doit pas chercher `\n`.
- `api/ce/component` donne l'identifiant du dernier calcul (`current.id`) : le lire avant le scanner, puis attendre un identifiant différent.
- Un essai réel de `gqs analyse` sur GQS lui-même a révélé deux défauts que les tests ne voyaient pas : JaCoCo à 0 % à l'étape de préparation du bac à sable (PR 35) et six faux positifs Gitleaks sur `curl -u` dans les workflows (PR 37). Faire un essai réel à la fin de chaque étape de contrôle.
- Un test réel Docker qui lit deux canaux (stdout et stderr) peut changer d'ordre d'une fois à l'autre : fusionner avec `2>&1` (PR 39).
- `.gitleaksignore` est gardé : `secrets.yml` lit tout l'historique Git, qui contient encore les anciens `curl -u`.
- Les images `gqs-maven:<version>` et `gqs-spotbugs:…` se construisent à la main (les images publiques se téléchargent seules). `GQS_SONAR_TOKEN` doit être dans le terminal qui lance `gqs analyse` (un compte `gqs-analyse` se crée avec `.\infra\sonar\creer-compte-gqs.ps1`). Une seule analyse à la fois.

## Pile technique

| Besoin | Choix |
|---|---|
| Langage et build | Java 25, Maven (wrapper), modules `gqs-core` (Java pur), `gqs-adapters`, `gqs-cli`, plus tard `gqs-web` |
| Ligne de commande | picocli |
| Fichier `gqs.yml` | SnakeYAML Engine (ne crée aucun objet à partir du fichier) |
| Clone | JGit, sans sous-modules |
| Bac à sable | Docker via la commande `docker`, derrière une interface `Sandbox`, réseau filtré par Squid ; gVisor pour le web |
| Analyse | SonarQube Community Build + sonar-scanner CLI, dans un conteneur de confiance (le jeton n'entre jamais dans le bac à sable) |
| API Sonar | `HttpClient` du JDK + Jackson |
| File d'attente | SQLite (`sqlite-jdbc`) puis PostgreSQL, schéma géré par Flyway |
| Tests | JUnit 6, AssertJ, Mockito, WireMock, Testcontainers, ArchUnit, PIT |
| Web | Spring Boot, Spring Security, Thymeleaf |
| Contrôles en plus de Sonar | SpotBugs + Find Security Bugs, Trivy, Gitleaks (D14) ; plus tard OWASP ZAP, Playwright |
| CI (GitHub Actions) | `scripts.yml` (ShellCheck, PSScriptAnalyzer, Compose), `secrets.yml` (Gitleaks), `codeql.yml`, Dependabot ; depuis G4 : `build.yml` (Maven, JaCoCo, SonarCloud) ; plus tard `mutation.yml` (PIT, D16) |

## Étapes

| Étape | Contenu |
|---|---|
| G1 | Sonar local en Docker |
| G1b | CI de base : scripts, secrets, CodeQL, Dependabot |
| G2 | Barrière « GQS » créée par un script (API Sonar) |
| G3 | Essai à la main sur Ladybug ; point d'arrêt pour décider |
| G4 | Entrée par URL : `gqs analyse <url>`, clone, SHA figé |
| G5 | Bac à sable : conteneur jetable, non-root, limites, réseau coupé pendant build et tests |
| G6 | Détection du projet : Maven, version de Java, `gqs.yml` (D22 à D25 ; règle LTS : D26) |
| G7 | Analyse Sonar dans le conteneur de confiance (terminée ; D28 à D32) |
| G7-ts | TypeScript des modules web jugé par Sonar, avec sa couverture (terminée ; D33 à D36) |
| G7b | Contrôles de sécurité en plus de Sonar (D14), un `QualityCheck` chacun. G7b-1 Gitleaks (D42), G7b-2 Trivy (D43) et G7b-3 SpotBugs (D44) et G7b-4 avertissements (D45) : terminée (PR 30 à 39) ; essais réels du 25/12/2026 sur GQS et Ladybug : publiables avec avertissements |
| G8a | Cœur du verdict : trois états, contrôles par techno, code de sortie (D37) |
| G8b | Verdict JSON global : contrôles barrière et couverture, option `--json`, code de sortie du verdict (terminée ; D38, D39) |
| G8c | Verdict par techno (java, typescript) : mesures Sonar par fichier (terminée ; D40) |
| G9a | File d'attente : `gqs ajoute <url>` (D46) |
| G9b | `gqs traite` : un projet à la fois, verrou, reprise après un arrêt |
| G9c | Taille d'un clone limitée et ménage des projets Sonar |
| W1–W5 | Web : API, worker, pages, comptes (W4a–W4e), hébergement |
