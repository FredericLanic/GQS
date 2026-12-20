# Audit technique de Ladybug en vue du pipeline GQS

Date : 13/12/2026. Audit en lecture seule.

## Synthèse

- **Le jeu est prêt à être testé par un pipeline** : build réussi, 1 681 tests verts, couverture très au-dessus des seuils GQS.
- **Il est autonome à l'exécution** : un seul jar, pas de base de données, aucun appel réseau sortant trouvé dans le code.
- **Trois manques face au GQS** : aucun test navigateur Playwright, pas de Golden Master rejouable depuis le navigateur, pas d'analyse de sécurité exécutable dans le worker (hors `npm audit`).
- **Deux réglages à prévoir pour un conteneur** : `--server.address=0.0.0.0` et un dossier temporaire inscriptible.

## Portée et limites de l'audit

| Point | Détail |
|---|---|
| Code audité | branche `etape-15b-s6-solo`, commit `80b6b77` **plus 12 fichiers modifiés non commités et 2 fichiers `.bat` non suivis**. Les chiffres ci-dessous ne sont donc pas liés à un commit précis, ce que le GQS exigera. |
| Méthode | build et tests lancés sur une copie hors du dépôt. `git status` identique avant et après. |
| Machine | Windows 11, avec écran, réseau et cache Maven déjà rempli. Le worker GQS sera sous Linux, sans écran et isolé. |
| Non vérifié | image Docker, exécution sous Linux (voir `.github/workflows/build.yml`, job `ubuntu-latest`), mutation PIT, marathon du robot, mémoire consommée, failles des dépendances Java, historique Git pour les secrets. |

---

## 1. Stack technique et versions

| Élément | Version | Source |
|---|---|---|
| Java | 21 (audit : Temurin 21.0.13) | `pom.xml`, `java.version` |
| Maven | 3.9.9 sur le poste, pas de Maven Wrapper | `.mvn/` |
| Spring Boot | 3.5.16 (Spring 6.2.19, Tomcat 10.1.55) | `pom.xml`, contenu du jar |
| Jackson / Logback / log4j-api | 2.21.4 / 1.5.34 / 2.25.5 | contenu du jar serveur |
| Node.js | v26.15.0, téléchargé par Maven | `modules/ladybug-web/pom.xml` |
| TypeScript | 6.0.3 | `modules/ladybug-web/package.json` |
| Vite / Vitest | 8.4.2 / 5.1.2 | `package.json` |
| Rendu web | PixiJS 8.23.0 (canvas) | `package.json` |
| Rendu bureau | Swing | `modules/ladybug-swing` |
| Manette (bureau seul) | Jamepad 2.30.0.0 (bibliothèques natives SDL) | `modules/ladybug-desktop/pom.xml` |
| Qualité | JaCoCo 0.8.16, PIT 1.19.1, ArchUnit 1.5.1, SonarQube Cloud, CodeQL | `pom.xml`, `.github/workflows/` |

JUnit 5, AssertJ, Mockito et Lombok suivent les versions fixées par Spring Boot.

---

## 2. Architecture et point d'entrée

```
pom.xml                  parent Maven, 7 modules
.mvn/                    réglages Maven du projet (Maven Central)
.github/workflows/       build, codeql, mutation, marathon, release
modules/
  ladybug-core/          règles du jeu en Java pur
  ladybug-protocol/      messages JSON entre serveur et navigateur
  ladybug-spring/        assemblage Spring, application-context.xml
  ladybug-web/           page TypeScript (PixiJS), construite par Vite
  ladybug-server/        serveur web, WebSocket
  ladybug-desktop/       socle bureau : sons, manette
  ladybug-swing/         interface Swing
doc/                     documentation
releases/                anciens jars commités (environ 99 Mo)
```

### Build et lancement

| But | Commande |
|---|---|
| Build complet avec tests | `mvn -B clean verify` |
| Serveur web | `java -jar modules/ladybug-server/target/ladybug-server-0.10.0-SNAPSHOT.jar` |
| Jeu de bureau | `java -jar modules/ladybug-swing/target/ladybug-0.10.0-SNAPSHOT.jar` |
| Développement du front | `npm run dev` dans `modules/ladybug-web`, serveur lancé à côté |

Points d'entrée : `com.kycox.game.server.ServerApplication` (web) et `com.kycox.game.Application` (bureau).

**C'est le serveur web que le portail a intérêt à valider** : le jeu de bureau demande un écran.

### Ports et configuration

- Port **8080** ; page sur `/`, WebSocket sur `/game`.
- Écoute sur `localhost` par défaut (`ServerApplication.java`). Constaté : `127.0.0.1` seulement.
- `--server.port`, `--server.address`, `--ladybug.maxGames` (3 par défaut), `--ladybug.config=file:…`.
- Options Java à placer avant `-jar` : `-Dladybug.seed`, `-Dladybug.litLamp`, `-Dladybug.startLevel`, `-Dladybug.debug`.
- Fichiers pris dans le dossier de lancement : `application.properties`, `ladybug.properties`, `config/application-context.xml`, `levels/level-N.txt` (`doc/outils-et-options.md`).

### État du jeu

- Parties **en mémoire**, sans base de données ni compte.
- Une partie commune permanente, plus 3 parties au plus.
- Niveau sauvegardé dans `<java.io.tmpdir>/ladybug-server/game-N` (bureau : `<tmp>/labybug`).
- Pas de `localStorage` dans le front.

### Autonomie

Oui à l'exécution. La recherche de clients HTTP et de sockets dans le code principal n'a rien trouvé. La seule adresse externe du JavaScript construit est `http://www.pixijs.com`, qui ressemble à une simple mention de PixiJS (usage non vérifié en exécution).

Le **build**, lui, a besoin du réseau (Maven Central, Node, npm) si les caches sont vides.

---

## 3. Tests et couverture

### Résultat de l'exécution

`mvn -B clean verify` : **BUILD SUCCESS en 8 min 15 s**.

| Module | Tests | Lignes | Branches |
|---|---|---|---|
| `ladybug-core` | 871 | 98,8 % | 96,2 % |
| `ladybug-protocol` | 41 | 100 % | 100 % |
| `ladybug-spring` | 12 | 100 % | sans branche |
| `ladybug-server` | 102 | 99,6 % | 94,7 % |
| `ladybug-desktop` | 118 | 98,7 % | 92,4 % |
| `ladybug-swing` | 408, dont 1 ignoré | 98,9 % | 91,2 % |
| **Total Java** | **1 552** | **98,9 %** | **93,8 %** |
| `ladybug-web` (Vitest) | 129 | 99,72 % | 98,68 % |

Aucun échec. Le test ignoré est le marathon (`GeneratedMarathonTest`), activé par `-Dmarathon.parties`.

Seuils GQS (lignes > 80 %, branches ≥ 70 %) : **atteints**.

### Seuils configurés dans le dépôt

- Front : 80 % par fichier, imposé par Vitest (`vite.config.ts`).
- Java : **aucun seuil bloquant dans Maven** (JaCoCo sans objectif `check`). Le contrôle passe par SonarQube Cloud sur le nouveau code et par le script `couverture-branche`. Le GQS devra donc appliquer lui-même ses seuils sur les rapports `jacoco.xml` et `lcov.info`.
- Mutation PIT : seuil de 60 %.

### Types de tests présents

| Type | Où | Commande |
|---|---|---|
| Unitaires et intégration (JUnit 5, Mockito) | `modules/*/src/test` | `mvn test` |
| WebSocket de bout en bout en Java | `WebSocketGameTest` | `mvn test` |
| Architecture (ArchUnit) | `ArchitectureTest` et équivalents | `mvn test` |
| Golden Master | `GoldenMasterGameTest`, générateur, bordures, rendus | `mvn test` |
| Robot | `AimingBot`, `BotGameTest`, `GeneratedMarathonTest` | `marathon.yml`, `scripts/` |
| Front (Vitest) | `modules/ladybug-web/src/**/*.test.ts` | `npm test` |
| Mutation (PIT) | modules core, spring, desktop, swing | `mvn test-compile org.pitest:pitest-maven:mutationCoverage` |

**Absents** : Playwright, Cypress, Stryker.

Sans écran, les tests de `ScreenTest` et `MainFrameTest` qui ouvrent une fenêtre se sautent : le nombre de tests ignorés sera plus élevé dans le worker.

---

## 4. Faisabilité pour le pipeline GQS

### Déterminisme et Golden Master

- Tout le hasard du jeu passe par `tools/GameRandom.java`, avec graine imposable (`-Dladybug.seed`), écrite dans les logs.
- **En Java, dans le même processus** : le rejeu fonctionne (`GameDriver`, graine 42, 3 000 battements).
- **Depuis le navigateur : non reproductible**, même avec une graine. Le générateur est unique et partagé par toutes les parties, la partie commune tourne dès le démarrage, et les touches arrivent selon l'horloge réelle.
- `--ladybug.server.autostart=false` (`GameConfiguration.java`) arrête la boucle pour les tests Java, sans moyen d'avancer pas à pas depuis l'extérieur.
- Conclusion : garder le Golden Master Java existant comme preuve de non-régression.

### Robot et Playwright

| Besoin | Possibilité actuelle |
|---|---|
| Cliquer dans les menus | DOM classique avec identifiants : `#menu-solo`, `#ready`, `#start` |
| Jouer | flèches du clavier (`src/input/keyboard.ts`) |
| Lire l'état du jeu | rien dans `window`, et le jeu est dessiné sur un canvas |
| Contourner | lire les messages JSON `frame` et `layout` du WebSocket avec Playwright : **aucune modification de Ladybug** |
| Robot sans navigateur | client WebSocket qui parle le protocole (version dans `protocol/messages.ts`) |

### Sécurité et isolation

| Contrôle | Constat |
|---|---|
| Commandes système | aucune trouvée (`ProcessBuilder`, `Runtime.exec`) |
| Écriture disque | niveau sauvegardé et fichiers Tomcat dans le dossier temporaire ; l'outil `LevelGeneratorTool` écrit des niveaux, à la main seulement |
| Points d'entrée | `/` et `/game` ; `/actuator` répond 404 |
| Origine WebSocket | même origine : 101 ; origine étrangère : **403** (testé) |
| Comptes | aucun |
| Limites | 3 parties et file d'envoi bornée ; aucune limite trouvée sur le nombre de connexions, le débit de messages ou les essais de code de session (4 caractères) |
| En-têtes | pas de `Content-Security-Policy` ni de `X-Frame-Options` sur `/` (testé) |
| Mode debug | coupé d'origine ; `-Dladybug.debug=true` révèle les zones cachées, à interdire en ligne |
| Secrets | aucun motif trouvé dans les fichiers suivis (recherche par expressions, sans l'historique) |
| Dépendances | `npm audit` : 0 vulnérabilité. Java : non analysé ici (le `pom.xml` cite Dependabot, CodeQL tourne sur GitHub) |
| Binaires commités | `releases/*.jar` et `lib/lombok.jar`, qu'un scanner de dépôt signalera probablement |

---

## 5. Recommandations pour le portail

### À garder propre à Ladybug

Règles, niveaux, protocole, serveur, rendu, Golden Master Java et robot. Ladybug n'a pas à connaître le GQS : le pipeline lance le build, lit les rapports et pilote le jeu de l'extérieur.

À écrire côté GQS : tests Playwright, scan de sécurité, application des seuils, rapport JSON signé.

### Intégration par iframe ou reverse-proxy

- Le front utilise des chemins absolus (`/assets/…`, `/game`) : **donner au jeu son propre sous-domaine**, pas un sous-dossier.
- Le proxy doit transmettre l'en-tête `Host` et la mise à niveau WebSocket, sinon l'origine est refusée.
- L'iframe doit avoir le focus pour recevoir le clavier.

### Petits ajustements optionnels, pour plus tard

1. Réglage des origines WebSocket autorisées.
2. En-tête `frame-ancestors` limité au portail.
3. Base relative dans Vite et adresse `/game` relative, pour un hébergement en sous-dossier.
4. Un générateur aléatoire par partie, puis un mode pas à pas, pour un Golden Master depuis le navigateur.
5. Limites de connexions et de messages.
6. Seuil JaCoCo `check` dans Maven, et Maven Wrapper pour figer la version.

### Prérequis de l'image Docker de test (à valider par un premier essai)

- Linux avec **JDK 21** (`eclipse-temurin:21-jdk`).
- **Maven 3.9.x**.
- Cache `~/.m2` pré-rempli, avec l'archive Node **v26.15.0 pour Linux**.
- Cache npm pré-rempli pour `npm ci`, ou accès réseau pendant le seul build.
- `fontconfig` et une police (DejaVu) pour les tests AWT.
- Facultatif : `Xvfb`, pour exécuter aussi les tests qui ouvrent une fenêtre.
- **Playwright et Chromium**, ajoutés par le GQS.
- Dossier `/tmp` inscriptible.
- Lancement du jeu : `java -jar ladybug-server-….jar --server.address=0.0.0.0`.
- Réseau sortant coupé à l'exécution.
