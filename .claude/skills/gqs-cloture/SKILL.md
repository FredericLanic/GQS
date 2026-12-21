---
name: gqs-cloture
description: Clôture d'une session ou d'une étape GQS, en deux niveaux : légère par défaut (journal, décisions, fiche d'étape) ou complète avec `complete` (tableau de bord, pages web, sauvegarde, rapport). Seulement quand Frédéric tape /gqs-cloture.
disable-model-invocation: true
---

# Clôture GQS

Lancé par Frédéric avec `/gqs-cloture`, éventuellement suivi de `complete`. Propre à GQS : **ne lisez ni n'écrivez rien d'un autre projet** (tableau de bord, pages, skills, dossiers). Pas de nom d'un autre projet dans les pages.

Ce skill vaut feu vert pour **mettre à jour les documents listés ci-dessous**, rien d'autre : pas de build, pas de fusion de PR (Frédéric fusionne lui-même), pas de partage des pages (Frédéric s'en charge). Les fichiers du dépôt passent par une branche, un diff montré à Frédéric, un commit `[Doc]` et une PR vers `develop`, jamais un commit sur `develop`.

## Clôture légère (par défaut, fin de session)
1. Constatez : `git status --short`, `git log --oneline -15`, `gh pr list --state all --limit 10`. Ne rien inventer : ce qui n'est pas vérifié se dit « non vérifié ».
2. Ajoutez au journal du tableau de bord local une entrée (`~/Documents/Claude/gqs/dashboard/donnees/data/gqs/journal/jNN.json`, `order` croissant) : ce qui a été dit, décidé ou reporté. On ne régénère pas la page.
3. Si une décision change, ou si une leçon est apparue : `decisions.md` (édition ciblée, pas de réécriture), y compris l'état des étapes.
4. Si l'étape a changé : sa fiche `doc/etapes/Gx.md`. `README.md` seulement si le mode d'emploi a changé. `CLAUDE.md` si une règle a changé.
5. Pour les fichiers du dépôt, montrez le diff et attendez le « vas-y » de Frédéric avant le commit et la PR.

C'est tout. Pas de pages web, pas de sauvegarde.

## Clôture complète (`/gqs-cloture complete`)
Faites d'abord la clôture légère, puis :

1. **Fixez les chiffres de référence, une seule fois**, et recopiez-les à l'identique partout : dernière PR fusionnée et dernier commit de `develop` (`git log -1`), nombre de tests (dernier `mvnw verify`), couverture, étape en cours, date du jour. Un chiffre qui n'a pas été remesuré garde sa date de mesure dans la phrase. Comparez aussi le dernier commit de `develop` avec celui noté au tableau de bord : une PR fusionnée sans Claude ne déclenche rien.
2. **Tableau de bord local** `~/Documents/Claude/gqs/dashboard/` : modifiez les JSON de `donnees/data/gqs/` (`steps`, `decisions`, `health`, `tooling`, `ideas`, `journal`) : statuts, mesures, nouvelles décisions, **chaque nouvelle idée**, journal. Puis `py ~/.claude/skills/dashboard-local/scripts/generer.py projet ~/Documents/Claude/gqs/dashboard`. Ne supprimez aucune donnée sans demander.
3. **Pages web** (privées ; adresses et sources dans `~/Documents/Claude/gqs/pages/adresses.md`). Par édition ciblée (`edit_version`) ou `publish_files` avec la `base_version` lue par `get_artifact` :

   | Page | Quoi mettre à jour |
   |---|---|
   | Accueil | chiffres, étapes terminées |
   | Visite guidée | chiffres, étapes faites et à faire, limites |
   | Tableau de bord | étapes, santé, journal, chiffres, prochaine étape |
   | Côté technique | décisions, architecture si elle a changé, qualité, limites |
   | Liens | nouveaux documents ou fiches d'étape |

   **Si une nouvelle page apparaît, ajoutez-la à `adresses.md` et à ce tableau.** Pages génériques : pas de nom de client ni d'autre projet, aucune donnée privée.
4. **Copies locales** : les sources `.html` de `~/Documents/Claude/gqs/pages/` doivent rester identiques aux pages en ligne.
5. **Sauvegarde des sessions** : copiez les conversations de GQS (`~/.claude/projects/C--Users-frede-GQS/*.jsonl`) dans `~/Documents/Claude/gqs/sessions/`, sans rien supprimer ni écraser un fichier plus récent. Pas de dépôt privé pour l'instant (choix de Frédéric).
6. **Rapport final**, un tableau « document → mis à jour / inchangé / non fait (pourquoi) », avec les chiffres de référence utilisés et ce qui n'a pas pu être remesuré. Documents : journal, `decisions.md`, fiche d'étape, README, `CLAUDE.md`, tableau de bord local, les cinq pages web, copies locales, sauvegarde des sessions. Avant de dire « fini », vérifiez par un `grep` que le nombre de tests et la dernière PR sont identiques dans toutes les copies locales. Terminez par les liens des pages mises à jour et rappelez que leur partage reste à la main de Frédéric.

Économie : pour chaque page, une édition ciblée plutôt qu'une relecture et une republication complètes.
