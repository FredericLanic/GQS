# G7-typescript : juger le TypeScript des modules web

Date : 21/12/2026. Suite de G7 : le premier essai sur Ladybug avait montré que le TypeScript de `modules/ladybug-web`
n'était pas jugé (G7g, `src/main/java` seulement). Ici, il l'est, sans élargir ce que le code d'un inconnu peut atteindre.

## Objectif
Faire analyser par Sonar le TypeScript des modules web d'un projet Maven, avec sa couverture, en gardant les règles de
G7 : sources d'origine, jeton seulement dans le conteneur de confiance, aucun réglage du dépôt lu.

## Ce qui a été fait
- **Détection** : un module web est un module Maven (lu par `PomReader`) qui contient `package.json` et `tsconfig.json`.
  Seule leur présence compte : aucun des deux n'est lu. `ProjectDescription.webModules` n'admet que des noms sûrs
  (jamais `..`, jamais d'option), car ils finissent dans les propriétés du scanner.
- **Propriétés du scanner** : `src/**/*.ts` et `*.tsx` de chaque module web ; tests = `*.test.ts`, `*.spec.ts`,
  `__tests__/**`, `testing/**`. Node de l'image du scanner seulement (`/usr/bin/node`, jamais celui du build),
  mémoire de Node fixée, et un `tsconfig` écrit par GQS (`/scan/tsconfig.gqs.json`) à la place de celui du dépôt.
- **Couverture** : la préparation (sans réseau) lit `coverage/lcov.info` ou `target/coverage/lcov.info` de chaque
  module web dans le volume du build, en lecture seule. Elle coupe à 8 Mio, retire les fichiers dont le chemin est absolu
  ou sort du dépôt, et met le dossier du module devant chaque chemin (Vitest écrit des chemins relatifs à son module,
  Sonar les cherche depuis la racine). Le résultat est `/scan/lcov.info`.
- **Rapport** : `Code : 15354 lignes (java 13254, ts 2100)` : les langages que Sonar a réellement jugés, pour que le
  TypeScript non reconnu se voie.

## Vérifications
- `mvnw verify` complet (rejoué après la relecture), couverture de 80 % par classe tenue.
- Essai réel sur SonarQube jetable : petit projet avec un module web, deux analyses ; les langages sont `java` et `ts`,
  la couverture est entre 1 et 99,9 % (le Java est à 100 %, le TypeScript à 50 % : seul le `lcov.info` lu peut donner
  moins de 100).
- **Dépôt piégé** : `tsconfig.json` avec `extends: /etc/passwd` et `include` hors du dépôt, `package.json` avec un
  script `postinstall`, `lcov.info` avec des fichiers `/etc/passwd` et `../../../../etc/shadow`. Résultat identique à
  l'essai propre : les fichiers piégés ne sont ni lus ni exécutés.
- Test avec un vrai Docker : le script de préparation écrit le `tsconfig`, garde les bons chemins du `lcov.info`
  (avec le dossier du module) et retire les mauvais.
- **Couverture chiffrée** : le projet d'exemple a 1 ligne Java couverte sur 1 et 1 ligne TypeScript couverte sur 2 dans son
  `lcov.info` : le test exige exactement 66,7 %, pas seulement « entre 1 et 99,9 % ».
- **Cas du `lcov.info`** (vrai Docker) : fichier de plus de 8 Mio sans saut de ligne final (borné à 8 Mio, le suivant reste
  lisible), fichier coupé en plein enregistrement, chemin piégé dans un fichier coupé. Le lien symbolique est essayé dans le test
  de la préparation (copie des sources).
- **Essai sur Ladybug (21/12/2026)** : barrière « GQS » réussie, 97,1 % de couverture, 18 482 lignes (java 15 939, ts 2 543),
  0 bug, 0 vulnérabilité, notes A. G3 donnait 17 465 lignes et 97,3 % : l'écart vient de l'évolution de Ladybug depuis. Taille
  de référence pour repérer plus tard un dépôt qui dépasserait les limites du scanner (`/tmp` de 1 Go, 4 Go de mémoire).

## Limites
- `lcov.info` vient du build d'un inconnu : il peut être fabriqué (même limite que `jacoco.xml`, à regarder en G8).
- `node_modules` n'est pas monté : l'analyse est un peu moins précise sans les types des bibliothèques.
- Les chemins de couverture ne sont cherchés que dans `coverage/` et `target/coverage/` du module.
- Un module web dont le dossier a un nom peu sûr (espace, caractère spécial) est laissé de côté : son TypeScript n'est
  pas jugé, et le rapport ne le compte pas.
- Le TypeScript hors d'un module Maven n'est pas jugé (GQS juge du Java Maven).
- Le conteneur de préparation lit des fichiers du build sans réseau. Un `lcov.info` qui est lui-même un lien symbolique est
  refusé (essayé avec un vrai Docker) ; un lien posé sur un *dossier* (`target -> /usr/lib`) n'est pas détecté : seul un
  fichier nommé `lcov.info` peut alors être lu, dans l'image du scanner, qui ne contient ni jeton ni secret de GQS.
- Les chemins `SF:` absolus (`/…`) et ceux qui contiennent `..` sont retirés ; un chemin Windows (`C:\…`) ne l'est pas, mais
  Sonar ne lit pas le fichier cité, il le cherche dans les fichiers du projet.
- La détection lit toujours les `pom.xml` des modules, même quand `gqs.yml` donne le Java (il faut les dossiers des modules) :
  un `pom.xml` refusé fait donc échouer la détection dans ce cas aussi.
- Un `lcov.info` coupé à 8 Mio perd sa fin sans avertissement.
- Le scanner lance Node pour SonarJS, qui hérite de l'environnement du scanner, donc du jeton : même risque que G7
  (défaut de Sonar, pas du dépôt), mêmes parades (compte non administrateur, réseau limité à Sonar, jeton révocable).
- `src/testing/**` et `testing/**` comptent comme des tests : un autre dossier de faux objets compterait comme du code.

## Décisions
D33 à D36 dans `decisions.md`.
