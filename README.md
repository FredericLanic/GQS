# GQS : Game Quality Standard

Outil qui juge la qualité et la sécurité d'un projet à partir de l'URL de son dépôt GitHub :
il clone un commit précis, lance le build et tous les tests dans un bac à sable,
fait analyser le code par SonarQube, puis rend un verdict.

Le plan, la pile technique et les choix faits sont dans [decisions.md](decisions.md).

## Prérequis

- Docker (Docker Desktop sur PC et Mac).
- Sous Linux seulement : `sudo sysctl -w vm.max_map_count=524288` (demandé par SonarQube).

## Serveur SonarQube local

| Action | PC (PowerShell) | Mac, Linux |
|---|---|---|
| Démarrer | `.\infra\sonar\demarrer-sonar.ps1` | `./infra/sonar/demarrer-sonar.sh` |
| Arrêter | `.\infra\sonar\arreter-sonar.ps1` | `./infra/sonar/arreter-sonar.sh` |

Au premier démarrage, le script crée `infra/sonar/.env` avec un mot de passe aléatoire pour la base.
SonarQube répond ensuite sur http://localhost:9000, depuis ce poste seulement.
Le compte d'origine est `admin` / `admin` : SonarQube demande de changer ce mot de passe à la première connexion.

## Licence

GQS est distribué sous licence [GNU Affero General Public License v3](LICENSE) ou toute version ultérieure.
