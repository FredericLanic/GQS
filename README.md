# GQS : Game Quality Standard

Outil qui juge la qualité et la sécurité d'un projet à partir de l'URL de son dépôt GitHub :
il clone un commit précis, lance le build et tous les tests dans un bac à sable,
fait analyser le code par SonarQube, puis rend un verdict.

Le plan, la pile technique et les choix faits sont dans [decisions.md](decisions.md).

## Prérequis

- JDK 25 (Eclipse Temurin), pour construire et lancer GQS.
- Docker (Docker Desktop sur PC et Mac), démarré, avec accès à internet pour la file d'attente, les tests du bac à sable et les analyses.
- Sous Linux seulement : `sudo sysctl -w vm.max_map_count=524288` (demandé par SonarQube).

## Construire

| PC (PowerShell) | Mac, Linux |
|---|---|
| `.\mvnw.cmd verify` | `./mvnw verify` |

Le build échoue si une classe est couverte à moins de 80 % ou si le cœur (`gqs-core`) dépend d'autre chose que du JDK.

Les essais de la file d'attente lancent leur propre PostgreSQL, sans Docker (D69) ; la base de ce poste n'est pas touchée.
Si un build est coupé, ce serveur peut rester actif et empêcher `mvn clean`. Il accepte un administrateur sans mot de
passe sur la boucle locale : l'arrêter même s'il ne gêne pas. Sous Windows (aucun build ne doit tourner) :

```powershell
Get-Process postgres -ErrorAction SilentlyContinue | Where-Object Path -like '*embedded-pg*' | Stop-Process
```

## Construire les images des analyses

Une image par version de Java (17, 21 et 25). Une fois, puis après chaque changement dans `infra/sandbox`,
au moins pour les versions dont vous avez besoin :

```
docker build --build-arg JDK=17 -t gqs-maven:17 infra/sandbox
docker build --build-arg JDK=21 -t gqs-maven:21 infra/sandbox
docker build --build-arg JDK=25 -t gqs-maven:25 infra/sandbox
```

Dependabot ne suit pas ces images (il y imposait Java 27, qui n'est pas LTS : décision D26). Pour savoir si une nouvelle
empreinte existe pour leurs tags (lecture seule, rien n'est téléchargé), de temps en temps :

| PC (PowerShell) | Mac, Linux |
|---|---|
| `.\infra\sandbox\check-images.ps1` | `./infra/sandbox/check-images.sh` |

Un workflow GitHub (`images.yml`) le lance **chaque lundi** : s'il trouve une nouvelle empreinte, son exécution échoue
et GitHub vous prévient par courriel. Il se lance aussi à la main (onglet Actions, « Run workflow »).

Code de sortie 0 : tout est à jour ; 1 : une empreinte a changé (la remplacer dans le `Dockerfile`, reconstruire les
images, puis `mvnw verify`) ; 2 : vérification impossible (Docker ou réseau).

## Utiliser

Après la construction, avec `JAVA_HOME` sur le JDK 25 (avec un Java plus ancien, le jar répond « GQS demande Java 25 » et s'arrête avec le code 1) :

| PC (PowerShell) | Mac, Linux |
|---|---|
| `& "$env:JAVA_HOME\bin\java.exe" -jar gqs-cli\target\gqs.jar analyse <url>` | `"$JAVA_HOME/bin/java" -jar gqs-cli/target/gqs.jar analyse <url>` |

L'adresse a la forme `https://github.com/auteur/depot`.

La commande clone le dépôt, annonce le commit jugé et le projet reconnu (par exemple
`Projet  : Maven, Java 21 (lu dans pom.xml)`), puis le construit et le teste dans un bac à sable Docker :
dépendances téléchargées à travers un proxy filtrant, build et tests sans réseau.
La signature GPG des jars est sautée (`-Dgpg.skip=true`) : le bac à sable n'a aucune clé.
Il fait ensuite analyser le code par SonarQube (voir « Analyse Sonar » plus bas) et affiche la barrière « GQS », la couverture et les autres mesures, puis le **verdict** : `publiable`, `publiable avec avertissements`, `refusé` ou `incertain`
(voir « Le verdict » plus bas).
Comptez quelques minutes (environ 5 pour Ladybug, plus l'analyse). Les autres contrôles de sécurité (bibliothèques, code Java) viendront ensuite.

Seuls les projets **Maven** sont pris en charge (un `pom.xml` à la racine). Le Java est choisi parmi 17, 21 et 25 :
GQS lit la version demandée par le `gqs.yml`, sinon par le `pom.xml`, sinon prend Java 21, puis choisit la première
image qui suffit. Ctrl+C arrête l'analyse et détruit le bac à sable.

### Le fichier `gqs.yml` (facultatif, à la racine du dépôt analysé)

```yaml
java: 21          # version de Java ; remplace ce que dit le pom.xml
maven:
  profiles: [ci]  # profils Maven à activer
```

Toute autre clé est refusée. Il n'y a pas de commande de test à donner : GQS lance toujours `mvn verify`.

| Option | Effet |
|---|---|
| `--ref=<ref>` | Branche, étiquette ou commit complet, au lieu de la branche par défaut |
| `--keep` | Garde le dossier du clone (sous `~/.gqs/work`, que GQS ne nettoie jamais) et affiche son chemin |
| `--json=<fichier>` | Écrit le verdict en JSON dans ce fichier. Un ancien fichier est supprimé dès le début (sauf si une autre analyse tourne déjà : GQS s'arrête alors sans rien toucher) : s'il n'y a pas de fichier, l'analyse a échoué avant le verdict |
| `-h`, `--help` | Affiche l'aide |

| Code de sortie | Sens |
|---|---|
| 0 | Verdict **publiable** (avec ou sans avertissements) : build, tests et analyse réussis, barrière « GQS » réussie, couverture d'au moins 80 % |
| 1 | Verdict **refusé** ou **incertain** (barrière refusée, couverture trop basse ou absente), ou échec : dépôt introuvable ou privé, référence absente, clone impossible, dépôt trop gros, projet non pris en charge ou `gqs.yml` refusé, préparation, build ou tests en échec, durée dépassée, Docker ou image absente, une autre analyse GQS déjà en cours, Sonar arrêté, jeton absent ou refusé, analyse en échec |
| 2 | Commande mal écrite : adresse refusée, option inconnue |
| 130 | Analyse interrompue (Ctrl+C) |

### Le verdict

Le verdict se déduit de contrôles, chacun réussi, réussi avec avertissements, échoué ou non évalué. Sept contrôles au plus :
la barrière « GQS » de Sonar et la couverture du dépôt entier (au moins 80 %), puis la couverture de chaque techno que
Sonar a comptée : `java` et `typescript` (au moins 80 % chacune). Une couverture globale élevée ne cache donc pas une
techno mal testée. La couverture d'une techno est calculée comme Sonar le fait : lignes et conditions, additionnées
fichier par fichier. Une techno sans rapport de couverture, ou avec trop de fichiers pour être lue (plus de 10 000, limite de Sonar),
est « non évaluée » : le verdict est alors `incertain`.

Le cinquième contrôle est `secrets` (portée `global`) : Gitleaks cherche les jetons et clés dans tout le dépôt, dans un
conteneur sans réseau. Un seul secret trouvé **refuse** le verdict ; l'écran dit « Secrets : … » et donne la règle, le
fichier et la ligne, jamais la valeur. Un « aucun trouvé » dit combien de fichiers ont été copiés pour la recherche (ils ne sont pas tous lus : voir les limites). Si la recherche est impossible, ou si aucun fichier n'a été copié, le contrôle est « non évalué ». Limites : l'historique Git, les archives et les binaires ne sont pas lus, et la liste
d'oublis par défaut de Gitleaks laisse passer `node_modules`, les fichiers de verrouillage et les images (D42).

Le sixième contrôle est `libraries` (portée `global`) : Trivy cherche les failles de gravité haute ou critique dans les
fichiers de dépendances du dépôt (`pom.xml`, `package-lock.json`, etc.). Une seule faille **refuse** le verdict ; l'écran
dit « Bibliothèques : … » et donne l'identifiant, la bibliothèque et la gravité. La base de vulnérabilités (environ 150 Mo
à télécharger, 1,8 Go sur disque) est mise à jour avant chaque recherche dans le volume Docker `gqs-trivy-cache`, par un
conteneur qui n'a aucune donnée du dépôt ; elle sert ensuite sans réseau. Si elle ne peut pas être mise à jour, le contrôle
est « non évalué ». Limite : les dépendances de dépendances Maven ne sont pas vues (D43). Lancer une seule analyse à la fois.

Le septième contrôle est `security` (portée `java`) : SpotBugs avec Find Security Bugs cherche les problèmes de sécurité dans
les classes que le build a compilées (injection SQL ou de commande, hasard prévisible, expression régulière dangereuse...).
Un seul problème de priorité **haute** **refuse** le verdict. Des problèmes de priorité **moyenne** seuls (souvent de
fausses alertes) sont des **avertissements** : le verdict est « publiable avec avertissements », le code de sortie reste 0
et le verdict les liste pour qu'on les relise (D45). L'écran dit « Code Java : … » et donne le type, la classe et la ligne,
jamais le code. Un « aucun problème » dit combien de classes ont été lues ; aucune classe lue, ou une recherche
impossible, donne « non évalué ». Limites : seuls les projets Maven Java sont vus, et des fausses alertes sont possibles,
sans liste d'oublis (D44). L'image se construit une fois, à la main :

```
docker build -t gqs-spotbugs:4.10.5-1.14.0 infra/spotbugs
```

| Verdict | Sens |
|---|---|
| `publiable` | Tous les contrôles ont été faits et sont réussis |
| `publiable avec avertissements` | Aucun échec, toutes les mesures sont là, mais au moins un contrôle demande une relecture (pour l'instant : problèmes de sécurité de priorité moyenne dans le code Java). Code de sortie 0 |
| `refusé` | Au moins un contrôle est échoué |
| `incertain` | Aucun échec, mais une mesure manque (par exemple pas de rapport de couverture) : on ne peut pas se fier au résultat |

Une couverture absente ou impossible n'est jamais comptée comme zéro : elle est « non évaluée ». Avec `--json=<fichier>`,
le verdict est écrit en JSON : numéro de format, dépôt, commit, verdict, code de sortie, la liste des contrôles (portée,
nom, état, valeur, seuil, détail) et les mesures globales (la couverture d'un contrôle est arrondie à une décimale, celle des mesures globales est celle de Sonar). Une valeur absente est `null` : pour la barrière, `actual`
et `threshold` valent toujours `null` et `detail` est vide si elle est réussie. Les noms du JSON sont en anglais
(`PUBLISHABLE`, `PUBLISHABLE_WITH_WARNINGS`, `PASSED`, `WARNING`, `gate`, `coverage`), l'écran est en français. Les contrôles par techno ont pour portée (`scope`)
`java` ou `typescript` ; le numéro de format est **2** depuis D45 (le verdict `PUBLISHABLE_WITH_WARNINGS` et l'état `WARNING` sont nouveaux : un lecteur du format 1 ne les connaît pas). L'écran donne aussi
la couverture de chaque langage mesuré (ligne « Par langage »).

## La file d'attente

`gqs add` met un dépôt en attente, sans rien télécharger ni analyser (il ne faut que la base, sans Sonar) :

| PC (PowerShell) | Mac, Linux |
|---|---|
| `& "$env:JAVA_HOME\bin\java.exe" -jar gqs-cli\target\gqs.jar add <url>` | `"$JAVA_HOME/bin/java" -jar gqs-cli/target/gqs.jar add <url>` |

L'option `--ref=<ref>` choisit une branche, une étiquette ou un commit ; son existence n'est pas vérifiée à l'ajout.
Un même dépôt (majuscules ignorées) et une même référence déjà en attente (ajoutés sans compte) ne sont pas ajoutés deux fois : GQS répond
« Déjà en attente » avec le numéro de la demande, et le code de sortie reste 0. La file est dans la [base PostgreSQL](#base-postgresql), à
démarrer avant. Code de sortie 1 si la file ne peut pas être lue ou écrite, 2 si l'adresse est refusée.

`gqs process` (sans argument) juge les dépôts de la file un par un, comme `gqs analyse`, puis s'arrête avec un résumé. Il
lui faut Docker, Sonar et le jeton, sauf si la file est vide (la base est toujours nécessaire). Le verdict de chaque dépôt est gardé dans la file, avec le
commit jugé et le même JSON que `--json`.

| Ce qui arrive | Ce que fait `gqs process` |
|---|---|
| Verdict, quel qu'il soit (même `refusé`) | Le garde, puis passe au suivant |
| Dépôt ou référence introuvable, dépôt trop gros ou nom de fichier interdit ou trop long, projet non pris en charge, build ou tests en échec, scanner en échec ou mesures impossibles alors que Docker et Sonar répondent | Note l'échec et sa raison, puis passe au suivant |
| Panne : Docker, Sonar, réseau pendant le clone, durée du clone dépassée | S'arrête ; le dépôt reste en attente |
| Ctrl+C ou arrêt brutal | S'arrête (code 130) ; le dépôt reste en attente, rien n'est enregistré pour lui |

Un dépôt resté en attente repasse derrière ceux qui ont été moins essayés : relancer `gqs process`, plusieurs fois si la panne revient. Après 5 essais sans
résultat, panne ou arrêt, sa demande est abandonnée : elle passe en échec à la prise suivante. Une demande notée
en échec peut être remise dans la file avec `gqs add`. Code de sortie : 0 si toute la file a été traitée, même avec des
dépôts refusés ; 1 si une panne l'a arrêtée.

**Taille d'un dépôt :** au plus 1 Go et 5 millions d'objets Git à télécharger (historique compris),
1 Go de fichiers et 100 000 fichiers et dossiers.
Au-delà, GQS refuse le dépôt avant d'écrire ses fichiers.

**Une seule analyse à la fois sur le poste :** si `gqs analyse` ou `gqs process` tourne déjà, l'autre commande le dit et
s'arrête avec le code 1 ; avec `--watch`, elle attend son tour. `gqs add` marche à tout moment.

**Après un arrêt brutal** (programme tué, plantage), des conteneurs, réseaux, volumes et clones peuvent rester. La
commande `gqs analyse` ou `gqs process` suivante les supprime en commençant, et le dit. Elle ne touche qu'aux objets Docker
qui portent l'étiquette d'un GQS fini, ou les siens restés d'une analyse précédente, jamais à un objet d'après son seul nom, et ne supprime aucun clone de `--keep`. Pour
voir ce qui porte une étiquette de GQS :

```bash
docker ps --all --filter label=com.kycox.gqs.pid
docker network ls --filter label=com.kycox.gqs.pid
docker volume ls --filter label=com.kycox.gqs.pid
```

### Le worker : `gqs process --watch`

À lancer depuis le dossier de GQS :

| PC (PowerShell) | Mac, Linux |
|---|---|
| `& "$env:JAVA_HOME\bin\java.exe" -jar gqs-cli\target\gqs.jar process --watch` | `"$JAVA_HOME/bin/java" -jar gqs-cli/target/gqs.jar process --watch` |

`gqs process --watch` ne s'arrête pas quand la file est vide : il juge chaque demande dès qu'elle arrive, qu'elle vienne de
`gqs add` ou de l'API web. Il se lance à la main et s'arrête par `Ctrl+C` (code 130). Sonar et le jeton sont vérifiés au
lancement : s'il manque quelque chose, il le dit et s'arrête avec le code 1.

| Ce qui arrive | Ce que fait le worker |
|---|---|
| File vide | Le dit une fois, puis la regarde toutes les 10 secondes |
| Verdict, ou échec par la faute du dépôt | Le garde, puis passe au suivant |
| Panne : Docker, Sonar, réseau, file inaccessible | Remet la demande en attente et réessaie après 1 minute, puis 2, 4, 8 et 15 au plus ; revient à 1 minute dès qu'un résultat est gardé |
| Une autre analyse GQS tourne | Attend son tour |
| `Ctrl+C` | S'arrête sans prendre d'autre demande ; celle en cours reste en attente |
| Erreur imprévue (défaut de GQS, disque plein) | S'arrête avec le détail |

Pendant l'attente qui suit une panne, aucune demande n'est jugée, même nouvelle. Un dépôt qui provoque toujours une panne est
réessayé après les autres, 5 fois au plus, puis abandonné ; une longue panne de réseau peut donc aussi faire
abandonner une demande saine, à ajouter de nouveau. Un worker qui attend n'empêche
pas `gqs analyse`.

## L'API et les pages web

L'API ajoute un dépôt à la file et dit où il en est. **Elle ne lance aucune analyse** : c'est toujours `gqs process` (avec `--watch` pour ne pas y penser) qui
juge. Elle n'écoute que sur ce poste (`127.0.0.1`, port 8087). Les pages demandent un compte, l'API demande le jeton local.

| Windows (PowerShell) | Linux / macOS |
|---|---|
| `& "$env:JAVA_HOME\bin\java.exe" -jar gqs-web\target\gqs-web.jar` | `"$JAVA_HOME/bin/java" -jar gqs-web/target/gqs-web.jar` |

Pour un autre port (pas 80), ajouter `--server.port=<port>`.

**Le jeton local.** Chaque appel de l'API, Swagger compris, doit donner le jeton gardé dans `~/.gqs/api.token`, créé au premier démarrage : sinon la
réponse est 401 (`TOKEN_REQUIRED`), après les contrôles de `Host` et `Origin` (403). Un conteneur Docker ordinaire peut joindre ce port, mais pas lire ce fichier. Un
programme lancé sous votre compte peut le lire : le jeton n'arrête pas celui-là, ni un conteneur à qui on donne le
dossier personnel ou l'accès à Docker. Ce n'est pas le jeton Sonar, que l'API ne voit pas. Pour en changer : arrêter
l'API, supprimer le fichier, la relancer.

| Appel | Effet | Réponses |
|---|---|---|
| `POST /api/analyses` avec `{"url": "https://github.com/auteur/depot", "ref": "main"}` | ajoute le dépôt (`ref` est facultative) | 201 ajoutée, 200 déjà en attente ou en cours parmi les demandes sans compte |
| `GET /api/analyses?page=1&size=20` | liste les demandes, page par page | 200, ou 400 |
| `GET /api/analyses/<numéro>` | suit la demande | 200, ou 404 |
| `DELETE /api/analyses/<numéro>` | supprime une demande en attente | 204, 409 si elle est en cours ou terminée, ou 404 |

Exemple, sous PowerShell :

```powershell
$token = Get-Content "$HOME\.gqs\api.token"
Invoke-RestMethod http://127.0.0.1:8087/api/analyses -Headers @{Authorization = "Bearer $token"} -Method Post -ContentType application/json -Body '{"url":"https://github.com/auteur/depot"}'
```

Sous Linux et macOS, sans montrer le jeton dans la liste des programmes :

```bash
printf 'Authorization: Bearer %s' "$(cat ~/.gqs/api.token)" | curl -H @- http://127.0.0.1:8087/api/analyses
```

La réponse donne `id`, `repository`, `ref` (`HEAD` pour la branche par défaut), `status` (`WAITING`, `RUNNING`, `DONE` ou `FAILED`),
`addedAt`, `startedAt`, `finishedAt`, `report` (le verdict en JSON) et `failure` (la raison d'un échec).

`RUNNING` veut dire que le `gqs process` qui a pris la demande tourne toujours et ne l'a pas rendue ; `startedAt` donne l'heure de la prise (seulement pendant `RUNNING`).
Sans résultat, la demande redevient `WAITING` : `gqs process` la rend après une panne ou un `Ctrl+C`, et un plantage a le même effet.
Après 5 prises sans résultat, elle passe en `FAILED` à la prise suivante.

Seule une demande `WAITING` se supprime, même abîmée : on peut ensuite ajouter de nouveau le dépôt.

Le jeton local est celui du propriétaire du poste : l'API voit et supprime **toutes** les demandes. Celles qu'elle ajoute,
comme celles de `gqs add`, n'ont pas de compte.

La liste donne `page`, `size`, `total` (toute la file) et `analyses`, la plus récente d'abord. Sans paramètre : page 1,
20 demandes ; `size` va de 1 à 100. Elle donne pour chaque demande `id`, `repository`, `ref`, `status`, `verdict`, `addedAt`, `startedAt`, `finishedAt` et `failure`,
sans le rapport. Une demande modifiée hors de GQS y figure avec son numéro et l'état `UNREADABLE`, sauf si
seul le contenu de son rapport est abîmé : la liste ne le vérifie pas.

**Les pages.** Ouvrir http://127.0.0.1:8087/ dans un navigateur, et se connecter avec son compte (voir
[Comptes](#comptes)) : nom et mot de passe, puis le code de l'application d'authentification. Le jeton local n'ouvre
aucune page. On y lit la liste des demandes, la plus récente d'abord, puis l'état de chacune ; la page d'une demande sans résultat
se recharge toute seule. Le formulaire en haut de la liste ajoute un dépôt ; s'il attend déjà pour votre compte, il mène à sa demande. Une
demande en attente se supprime depuis sa page (depuis la liste si elle est illisible), après une page de confirmation.
La page d'une demande en cours montre les étapes commencées (clone, bac à sable, Sonar, contrôles) et leur durée ; une étape
finie n'est pas forcément réussie. Quand un build échoue parce qu'il manque une dépendance, la page le dit, montre son
téléchargement et numérote l'essai suivant. Les étapes restent après le résultat (sous les contrôles d'une demande jugée).
Reconstruire `gqs.jar` : un ancien n'en note aucune, ou les efface au résultat.
La page d'une demande jugée explique son verdict : les contrôles, ce qui bloque d'abord, puis les mesures de Sonar ; le
rapport JSON se lit par l'API. Si ce rapport est abîmé ou contredit la file, la page garde le verdict et dit que son détail n'est
pas lisible. Les formulaires sont faits pour un navigateur : ils exigent l'en-tête `Origin` ; un programme utilise l'API.

**Swagger UI**, pour essayer les appels à la souris, est éteint par défaut. Pour l'allumer, ajouter
`--spring.profiles.active=swagger` au lancement, puis ouvrir http://127.0.0.1:8087/swagger-ui.html. Le navigateur
demande un nom, `gqs`, et un mot de passe : le jeton local. La page permet d'ajouter de vrais dépôts à la file et d'en
supprimer.

Une erreur donne `{"code": …, "message": …}`, avec l'un de ces codes : `INVALID_BODY`, `INVALID_URL`, `INVALID_REF`,
`INVALID_PAGE`, `BAD_REQUEST` (400), `TOKEN_REQUIRED` (401), `FORBIDDEN_ORIGIN` (403), `NOT_FOUND` (404), `METHOD_NOT_ALLOWED` (405), `NOT_ACCEPTABLE` (406),
`NOT_WAITING` (409), `REQUEST_TOO_LARGE` (413, au-delà de 4 Ko), `UNSUPPORTED_MEDIA_TYPE` (415), `QUEUE_FULL` (429, 100 demandes en attente),
`QUOTA_REACHED` (429, [quota d'un utilisateur](#comptes), sur les pages seulement),
`REQUEST_UNREADABLE`, `INTERNAL_ERROR` (500), `QUEUE_UNAVAILABLE` (503). Le détail d'une panne est dans la console de l'API.

## Comptes

**Qui voit quoi.** Sur le site, un utilisateur ne voit et ne supprime que ses demandes ; celle d'un autre répond comme un
numéro inconnu. Un administrateur voit tout, avec le nom de qui a ajouté chaque demande (« ce poste » sans compte : ligne de
commande, API, ou demande d'avant les comptes). Deux comptes qui ajoutent le même dépôt ont chacun leur demande, analysée
chacune. La limite de 100 demandes en attente est commune à tous.

**Quota.** Un utilisateur a au plus 3 demandes en attente (analyse en cours comprise) et en ajoute au plus 10 sur 24 heures
glissantes. Une demande supprimée avant que le worker l'ait prise ne compte plus ; prise au moins une fois, elle compte encore. Redonner un dépôt déjà en attente mène à sa demande,
même au quota. L'administrateur, la ligne de commande et l'API n'ont pas de quota.

**Inscription.** Pour ouvrir les pages du site, il faut un compte. La page de connexion mène à
http://127.0.0.1:8087/signup : un nom (3 à 32 caractères parmi a-z, 0-9, `.`, `_` et `-`, en commençant par une lettre ou un chiffre, majuscules ignorées) et un mot
de passe de 12 à 128 caractères, saisi deux fois. Le compte créé est toujours un utilisateur ; vient ensuite
l'activation du second facteur (voir « Première connexion »). Les essais d'inscription sont limités, tous noms confondus (un nom déjà pris compte aussi) :
après 5, l'attente double à chaque fois, jusqu'à 1 heure ; le compteur repart de zéro après un jour sans inscription. Un compte
d'utilisateur jamais activé garde son nom au moins 24 heures : l'inscription suivante, quel que soit le nom choisi, le supprime
ensuite. Tant qu'il existe, son mot de passe suffit à terminer l'activation.

**Désactivation.** Un administrateur voit tous les comptes sur http://127.0.0.1:8087/accounts (lien « Comptes » en haut des
pages) et peut désactiver ou réactiver chacun, sauf le dernier administrateur actif. Un compte désactivé est refusé à la
connexion comme un mauvais mot de passe, ses sessions ouvertes se ferment à la page suivante, et ses demandes en attente
restent là sans être analysées ni compter dans les 100 places de la file ; une analyse déjà commencée se termine. Un compte
qui a servi n'est jamais supprimé. La ligne de commande et le jeton local de l'API ne dépendent d'aucun compte.

**Administrateur.** Il ne se crée que par la ligne de commande, dans un terminal (la base doit tourner) :

```powershell
& "$env:JAVA_HOME\bin\java.exe" -jar gqs-cli\target\gqs.jar create-admin <nom>
```

Le mot de passe (de 12 à 128 caractères) est demandé deux fois, sans être affiché. La commande refuse de le lire ailleurs
que sur un terminal. Seule son empreinte Argon2id est gardée. Sous macOS ou Linux :
`"$JAVA_HOME/bin/java" -jar gqs-cli/target/gqs.jar create-admin <nom>`.

**Première connexion.** Après le mot de passe, la page montre un QR code à scanner avec l'application
d'authentification ; le premier code active le second facteur (TOTP, RFC 6238). Dix codes de secours à usage unique sont
alors montrés **une seule fois** : gardez-les à part du téléphone. Ensuite, chaque connexion demande le mot de passe puis
un code (de l'application, ou de secours). Le secret TOTP est chiffré dans la base avec la clé `~/.gqs/totp.key`, créée au premier TOTP.
**Sauvegardez cette clé à part de la base** : sans elle, aucun code TOTP ne peut plus être vérifié (les codes de secours
marchent encore), et GQS n'en crée pas une autre tant qu'un compte a un TOTP actif.

Votre application d'authentification doit accepter le TOTP en SHA-256 : certaines l'ignorent et calculent en SHA-1, leurs
codes sont alors refusés. Secure SignIn convient (essai du 31/12/2026).

**Limite d'essais.** Après 5 essais de mot de passe sur un nom, l'attente
double à chaque essai, jusqu'à 15 minutes ; après 30 essais tous noms confondus, jusqu'à 1 minute. Les codes du second
facteur ont leur propre compteur, par compte. Le compte repart de zéro après une connexion complète (mot de passe et
code), ou après un jour sans essai. Un programme qui insiste sur votre nom peut vous retarder au mot de passe tant qu'il
tourne. Pour remettre tous les compteurs à zéro, inscriptions comprises (la base doit tourner) :

```powershell
& "$env:JAVA_HOME\bin\java.exe" -jar gqs-cli\target\gqs.jar reset-login-attempts
```

**Mon compte.** Une fois connecté, le lien « Mon compte » (http://127.0.0.1:8087/account) permet de changer de mot de
passe, de téléphone ou de codes de secours. Chaque changement redemande le mot de passe actuel et un code (de
l'application ou de secours), avec les mêmes limites d'essais qu'à la connexion, et ferme les autres sessions du compte.
Un code ne sert qu'une fois : juste après la connexion, attendez le suivant. Pour un nouveau téléphone, la page montre un
QR code pendant 5 minutes ; l'ancien reste valable tant que le nouveau n'est pas confirmé par un code.

**Téléphone et codes de secours perdus.** Sur le poste de GQS, dans un terminal (la base doit tourner) :

```powershell
& "$env:JAVA_HOME\bin\java.exe" -jar gqs-cli\target\gqs.jar reset-account <nom>
```

La commande demande un nouveau mot de passe, retire le second facteur et les codes de secours et ferme les sessions. À la
connexion suivante, le compte active un nouveau TOTP. Un compte désactivé reste désactivé.

**Session.** Elle se ferme après 30 minutes sans activité (la page d'une demande en cours, qui se recharge, compte comme
une activité), après 8 heures dans tous les cas, au redémarrage du site, ou par « Se déconnecter ».

Le build de `gqs-core` vérifie aussi les tests du second facteur avec [PIT](https://pitest.org) : chaque modification
volontaire du code doit faire échouer un test (rapport dans `gqs-core/target/pit-reports`).

## Base PostgreSQL

La file d'attente et les comptes sont dans une base PostgreSQL (décision D68) : `gqs add`, `gqs process`,
`gqs create-admin`, `gqs reset-login-attempts`, `gqs reset-account` et l'API en ont besoin,
`gqs analyse` non.

| | PC (PowerShell) | Mac, Linux |
|---|---|---|
| Démarrer | `.\infra\database\start-database.ps1` | `./infra/database/start-database.sh` |
| Arrêter | `.\infra\database\stop-database.ps1` | `./infra/database/stop-database.sh` |

Au premier démarrage, le script crée `infra/database/.env` avec un mot de passe aléatoire. **Gardez ce fichier** : la base
ne s'ouvre qu'avec ce mot de passe. À chaque démarrage, le script le recopie dans `~/.gqs/database.password`, où GQS le
lit. Si `.env` est perdu, remettez-y la ligne `GQS_DB_PASSWORD=` avec le contenu de cette copie. Si les deux sont perdus,
il ne reste qu'à supprimer la base et son volume, **ce qui efface les données** :
`docker compose --project-directory infra/database --env-file infra/database/.env.example down --volumes`.
La base écoute sur `127.0.0.1:5433`, depuis ce poste seulement.

L'ancienne file `~/.gqs/queue.db` (SQLite) n'est plus lue : ses demandes ne sont pas reprises.

## Serveur SonarQube local

| Action | PC (PowerShell) | Mac, Linux |
|---|---|---|
| Démarrer | `.\infra\sonar\start-sonar.ps1` | `./infra/sonar/start-sonar.sh` |
| Arrêter | `.\infra\sonar\stop-sonar.ps1` | `./infra/sonar/stop-sonar.sh` |

Au premier démarrage, le script crée `infra/sonar/.env` avec un mot de passe aléatoire pour la base.
SonarQube répond ensuite sur http://localhost:9000, depuis ce poste seulement.
Le compte d'origine est `admin` / `admin` : SonarQube demande de changer ce mot de passe à la première connexion.

## Analyse Sonar

Après un build réussi, un conteneur « de confiance » lance le scanner de SonarQube sur les sources **d'origine** du commit
(sans `.git`) et lit, en lecture seule, ce que le build a produit (classes, bibliothèques, rapport JaCoCo). Il est le seul à
recevoir le jeton Sonar : le bac à sable ne le voit jamais. Son réseau ne mène qu'à Sonar.

À faire une fois :

1. **Relancer Sonar** pour créer le réseau fermé `gqs-sonar_scan` (le plan de G7 modifie `docker-compose.yml`) :
   `.\infra\sonar\stop-sonar.ps1` puis `.\infra\sonar\start-sonar.ps1`.
2. Créer la barrière « GQS » (voir plus bas), puis le **compte technique** `gqs-analyse` avec le jeton d'administration
   (`SONAR_TOKEN` dans `infra/sonar/.env`), qui n'est utilisé que par ce script :

| PC (PowerShell) | Mac, Linux |
|---|---|
| `.\infra\sonar\create-gqs-account.ps1` | `./infra/sonar/create-gqs-account.sh` |

   Le script écrit le jeton du compte, **une seule fois** (sans le montrer d'une autre façon). Le compte peut lancer des
   analyses et créer des projets, rien d'autre. Relancé, il remplace le jeton.
3. Donner ce jeton à GQS, dans un terminal : `$env:GQS_SONAR_TOKEN = "squ_…"` (PowerShell) ou
   `export GQS_SONAR_TOKEN=squ_…` (Mac, Linux). **Ne jamais y mettre le jeton d'administration.**

`gqs analyse` vérifie Sonar et le jeton **avant** le clone : sans eux, il s'arrête tout de suite avec la marche à suivre.
Le TypeScript des modules web (un module Maven qui a un `package.json` et un `tsconfig.json`) est jugé lui aussi, avec sa
couverture si le build a écrit `coverage/lcov.info` ou `target/coverage/lcov.info` ; la ligne « Code » du rapport donne les
langages comptés (`java 13254, ts 2100`). Le code du dépôt n'est jamais exécuté par le scanner.

Pendant le travail, l'avancement s'écrit sur la sortie d'erreur (clone, étapes du bac à sable, Sonar), avec un signe de vie
toutes les 30 secondes ; le rapport seul est sur la sortie standard.
Chaque dépôt devient un projet Sonar `gqs:auteur:depot`. Sans rapport JaCoCo dans le build du projet, la couverture est
annoncée « absente » (la barrière ne la voit pas). GQS ne supprime jamais un projet de Sonar :
voir « Ménage des projets Sonar ».

Un essai de bout en bout (vrai Docker, vrai Sonar, petit projet avec JaCoCo, deux analyses de suite) est le test
`SonarEndToEndTest` : sauté sans les variables `GQS_E2E_SONAR_URL`, `GQS_E2E_SONAR_NETWORK` (réseau fermé où Sonar a l'alias
`sonarqube`) et `GQS_SONAR_TOKEN`. La CI le lance avec un SonarQube neuf (`analyse-sonar.yml`).

## Ménage des projets Sonar

Un script d'administration, à lancer à la main, supprime les projets `gqs:auteur:depot` sans analyse depuis 90 jours. Il
utilise le jeton d'administration (`SONAR_TOKEN` dans `infra/sonar/.env`) ; les autres projets de Sonar ne sont jamais touchés.

| Action | PC (PowerShell) | Mac, Linux |
|---|---|---|
| Voir ce qui serait supprimé | `.\infra\sonar\clean-gqs-projects.ps1` | `./infra/sonar/clean-gqs-projects.sh` |
| Changer la durée | `… -Days 30` | `… --days 30` |
| Supprimer | `… -Delete` | `… --delete` |

Supprimer un projet efface son historique et les points sensibles déjà revus dans Sonar, et c'est définitif. Les verdicts de
la file restent, et une nouvelle analyse recrée le projet. Ne pas supprimer pendant `gqs analyse` ou `gqs process`.

## Barrière qualité « GQS »

Les seuils sont dans `infra/sonar/gqs-gate.conditions` (décision D2) :
notes A en fiabilité, sécurité et maintenabilité, au plus 3 % de lignes dupliquées, au moins 70 % de couverture.

1. Dans SonarQube : avatar, **My Account**, **Security**, puis générer un jeton de type **User Token**
   (il commence par `squ_`). Un « Global Analysis Token » (`sqa_`) n'a pas le droit de créer une barrière.
2. Ajouter à la main la ligne `SONAR_TOKEN=…` dans `infra/sonar/.env` (ignoré par git).
3. Créer la barrière, qui devient la barrière par défaut :

| PC (PowerShell) | Mac, Linux |
|---|---|
| `.\infra\sonar\create-gqs-gate.ps1` | `./infra/sonar/create-gqs-gate.sh` |

Le script peut être relancé : le résultat est le même. `-WhatIf` (PowerShell) montre les actions sans les faire.

## Ce que GQS contrôlera

| Contrôle | Outil |
|---|---|
| Qualité, duplication, couverture | SonarQube Community |
| Sécurité du code Java | SpotBugs avec Find Security Bugs (fait : G7b-3) |
| Bibliothèques vulnérables | Trivy (fait : G7b-2) |
| Jetons et clés dans le dépôt | Gitleaks (fait : G7b-1) |

SonarQube Community ne suffit pas pour la sécurité : voir l'[essai G3](doc/etapes/G3.md).

## Documentation

Chaque étape a sa fiche dans [doc/etapes/](doc/etapes/).

## Licence

GQS est distribué sous licence [GNU Affero General Public License v3](LICENSE) ou toute version ultérieure.
