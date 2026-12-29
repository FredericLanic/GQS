# PG1 : la base PostgreSQL de GQS

Date : 29/12/2026. Première des deux PR du passage à PostgreSQL (décision D68), avant les comptes (W4).

## Objectif
Avoir une base PostgreSQL propre à GQS, qui se démarre et s'arrête par un script. **GQS ne s'en sert pas encore** : la file
reste dans `~/.gqs/queue.db` jusqu'à PG2.

## Ce qui a été fait
- `infra/database/docker-compose.yml` : PostgreSQL 18, volume et réseau à part de ceux de Sonar, joignable depuis ce poste
  seulement (`127.0.0.1:5433`, pour laisser 5432 à un autre PostgreSQL).
- `start-database` et `stop-database` (`.ps1` et `.sh`). Au premier démarrage, un mot de passe aléatoire est écrit dans
  `infra/database/.env`. Le script attend que la base réponde.
- Si `.env` a disparu alors que le volume existe, le script s'arrête : un nouveau mot de passe n'ouvrirait pas la base.
- Le script refuse aussi le mot de passe du modèle. L'arrêt marche même sans `.env`.
- La CI valide aussi ce `docker-compose.yml`.
- Pas de suivi par Dependabot : l'image est désignée par sa version majeure, seule une version majeure serait proposée, et
  les données d'une version ne se lisent pas avec la suivante. Les correctifs s'obtiennent par
  `docker compose --project-directory infra/database pull`, puis le script de démarrage.

## Vérifications
Essais du 29/12/2026, sous Windows avec Docker Desktop, Sonar en marche à côté :
- premier démarrage, arrêt, redémarrage : une table d'essai est toujours là (puis supprimée) ;
- scripts `.ps1` et `.sh` (avec Git Bash) ;
- depuis un second conteneur, par le port publié : le bon mot de passe ouvre la base, un faux est refusé ;
- `.env` absent et volume présent (copie des scripts dans un autre dossier) : arrêt avec le message, aucun `.env` créé ;
- copie avec le `.env` du modèle : refusé ; arrêt depuis une copie sans `.env` (`.ps1` et `.sh`) : la base s'arrête ;
- relecture `gqs-reviewer` : un défaut (scripts `.sh` non exécutables) et trois remarques, repris ;
- PSScriptAnalyzer sans remarque. ShellCheck n'est pas installé sur ce poste : la CI le lance.
- Aucun code Java ne change : pas de build Maven sur ce poste.

## Limites et reste à faire (PG2)
- Remplacer SQLite par PostgreSQL dans la ligne de commande et le web, et retirer SQLite.
- Dire comment GQS lit le mot de passe : le jar ne peut pas supposer qu'il est lancé depuis le dépôt.
- Le compte `gqs` créé par l'image est administrateur de la base.
