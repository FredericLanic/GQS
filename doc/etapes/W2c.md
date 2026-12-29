# W2c : le ménage après un arrêt brutal

Date : 29/12/2026. Troisième des cinq parties de W2 (décisions D58 et D60).

## Objectif
Que le worker de W2 ne laisse pas s'accumuler conteneurs, réseaux, volumes et clones quand un GQS est tué : personne ne
sera là pour les supprimer. Et ne jamais supprimer ce qui sert encore, ou ce qui n'est pas à GQS.

## Ce qui a été fait
- `LabellingDockerCli` : ajoute à tout ce que GQS crée dans Docker les étiquettes `com.kycox.gqs.pid`,
  `com.kycox.gqs.started` et `com.kycox.gqs.home`.
- `HomeIdentifier` : l'étiquette `home` est un identifiant tiré au hasard, gardé dans `~/.gqs/home.id`. Le chemin du dossier
  ne suffit pas : deux distributions WSL peuvent avoir le même. Fichier abîmé : pas d'étiquette `home`, aucun ménage Docker.
- `DockerLeftovers` : supprime conteneurs, puis réseaux, puis volumes d'un programme certainement fini. S'arrête au premier
  délai dépassé (une minute), en disant ce qui a déjà été supprimé.
- `LeftoversCleanup` : Docker d'abord, puis les clones.
- `Runner` passe dans le paquet `adapters.program`, avec `isGone`, qui n'est pas le contraire de `isAlive` : dans le doute,
  les deux répondent non.
- `LocalWorkingDirectories` : les clones de `--keep` dans `~/.gqs/work`, tous les autres dans `~/.gqs/temporary-clones`,
  vidé au début de chaque analyse.
- Le ménage se fait au début de `gqs analyse` et de `gqs process`, sous le verrou d'analyse.

## Vérifications
- Build complet (`mvnw verify`, 29/12/2026) : réussi, 812 tests, 0 échec, 6 sautés ; seuils de couverture atteints.
- Avec un vrai Docker (`DockerLeftoversRealDockerTest`) : les objets d'un programme en vie, d'un autre dossier de GQS ou
  sans étiquette sont gardés ; ceux d'un programme tué sont supprimés.
- Essai à la main avec le vrai `gqs.jar analyse`, dans un dossier personnel d'essai, sous Windows :
  1. créateur en vie : rien n'est supprimé dans Docker ; l'ancien clone temporaire l'est, celui de `work` reste ;
  2. créateur tué, `home.id` abîmé : un avertissement, aucun objet Docker supprimé ;
  3. `home.id` remis : conteneur, réseau et volume supprimés, et annoncés ;
  4. nouvelle analyse : plus rien à supprimer, aucun message.
- Pas essayé : tuer GQS au milieu d'une vraie analyse complète (le programme tué était un petit programme d'essai qui crée
  ses objets avec le même code), ni deux distributions WSL qui partagent Docker, ni un dossier de clones dont la lecture
  échoue en cours de route.

## Limites
- Les objets créés avant W2c n'ont pas d'étiquette : ils restent, à supprimer à la main.
- Même chose pour les objets créés quand `home.id` était abîmé, ou avant qu'il soit supprimé.
- Un `~/.gqs` copié sur un autre système qui partage le même Docker garde le même identifiant : chacun pourrait supprimer
  les objets de l'autre. Supprimer `home.id` dans la copie.
- Un volume sans étiquette peut renaître si GQS est tué pendant le téléchargement d'une image. Très rare, sans danger.
- Les anciens clones de `~/.gqs/work` restent aussi : rien ne les distingue de ceux de `--keep`.
- Rien n'est nettoyé tant qu'aucune analyse n'est relancée.
- Si une suppression échoue pendant que GQS tourne, le reste attend la fin de ce programme, puis une nouvelle analyse.
