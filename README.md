# GQS : Game Quality Standard

Outil qui juge la qualité et la sécurité d'un projet à partir de l'URL de son dépôt GitHub :
il clone un commit précis, lance le build et tous les tests dans un bac à sable,
fait analyser le code par SonarQube, puis rend un verdict.

Le plan, la pile technique et les choix faits sont dans [decisions.md](decisions.md).

## Prérequis

- JDK 25 (Eclipse Temurin), pour construire et lancer GQS.
- Docker (Docker Desktop sur PC et Mac), démarré, avec accès à internet pour les tests et les analyses.
- Sous Linux seulement : `sudo sysctl -w vm.max_map_count=524288` (demandé par SonarQube).

## Construire

| PC (PowerShell) | Mac, Linux |
|---|---|
| `.\mvnw.cmd verify` | `./mvnw verify` |

Le build échoue si une classe est couverte à moins de 80 % ou si le cœur (`gqs-core`) dépend d'autre chose que du JDK.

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
| `.\infra\sandbox\verifier-images.ps1` | `./infra/sandbox/verifier-images.sh` |

Un workflow GitHub (`images.yml`) le lance **chaque lundi** : s'il trouve une nouvelle empreinte, son exécution échoue
et GitHub vous prévient par courriel. Il se lance aussi à la main (onglet Actions, « Run workflow »).

Code de sortie 0 : tout est à jour ; 1 : une empreinte a changé (la remplacer dans le `Dockerfile`, reconstruire les
images, puis `mvnw verify`) ; 2 : vérification impossible (Docker ou réseau).

## Utiliser

Après la construction, avec `JAVA_HOME` sur le JDK 25 (un Java plus ancien refuse le jar) :

| PC (PowerShell) | Mac, Linux |
|---|---|
| `& "$env:JAVA_HOME\bin\java.exe" -jar gqs-cli\target\gqs.jar analyse <url>` | `"$JAVA_HOME/bin/java" -jar gqs-cli/target/gqs.jar analyse <url>` |

L'adresse a la forme `https://github.com/auteur/depot`.

La commande clone le dépôt, annonce le commit jugé et le projet reconnu (par exemple
`Projet  : Maven, Java 21 (lu dans pom.xml)`), puis le construit et le teste dans un bac à sable Docker :
dépendances téléchargées à travers un proxy filtrant, build et tests sans réseau.
Comptez quelques minutes (environ 5 pour Ladybug). Les contrôles de qualité et le verdict viendront ensuite.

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
| `--keep` | Garde le dossier du clone (sous `~/.gqs/work`) et affiche son chemin |
| `-h`, `--help` | Affiche l'aide |

| Code de sortie | Sens |
|---|---|
| 0 | Build et tests réussis |
| 1 | Échec : dépôt introuvable ou privé, référence absente, clone impossible, projet non pris en charge ou `gqs.yml` refusé, préparation, build ou tests en échec, durée dépassée, Docker ou image absente |
| 2 | Commande mal écrite : adresse refusée, option inconnue |
| 130 | Analyse interrompue (Ctrl+C) |

## Serveur SonarQube local

| Action | PC (PowerShell) | Mac, Linux |
|---|---|---|
| Démarrer | `.\infra\sonar\demarrer-sonar.ps1` | `./infra/sonar/demarrer-sonar.sh` |
| Arrêter | `.\infra\sonar\arreter-sonar.ps1` | `./infra/sonar/arreter-sonar.sh` |

Au premier démarrage, le script crée `infra/sonar/.env` avec un mot de passe aléatoire pour la base.
SonarQube répond ensuite sur http://localhost:9000, depuis ce poste seulement.
Le compte d'origine est `admin` / `admin` : SonarQube demande de changer ce mot de passe à la première connexion.

## Barrière qualité « GQS »

Les seuils sont dans `infra/sonar/barriere-gqs.conditions` (décision D2) :
notes A en fiabilité, sécurité et maintenabilité, au plus 3 % de lignes dupliquées, au moins 70 % de couverture.

1. Dans SonarQube : avatar, **My Account**, **Security**, puis générer un jeton de type **User Token**
   (il commence par `squ_`). Un « Global Analysis Token » (`sqa_`) n'a pas le droit de créer une barrière.
2. Ajouter à la main la ligne `SONAR_TOKEN=…` dans `infra/sonar/.env` (ignoré par git).
3. Créer la barrière, qui devient la barrière par défaut :

| PC (PowerShell) | Mac, Linux |
|---|---|
| `.\infra\sonar\creer-barriere-gqs.ps1` | `./infra/sonar/creer-barriere-gqs.sh` |

Le script peut être relancé : le résultat est le même. `-WhatIf` (PowerShell) montre les actions sans les faire.

## Ce que GQS contrôlera

| Contrôle | Outil |
|---|---|
| Qualité, duplication, couverture | SonarQube Community |
| Sécurité du code Java | SpotBugs avec Find Security Bugs |
| Bibliothèques vulnérables | Trivy |
| Jetons et clés dans le dépôt | Gitleaks |

SonarQube Community ne suffit pas pour la sécurité : voir l'[essai G3](doc/etapes/G3.md).

## Documentation

Chaque étape a sa fiche dans [doc/etapes/](doc/etapes/).

## Licence

GQS est distribué sous licence [GNU Affero General Public License v3](LICENSE) ou toute version ultérieure.
