---
name: gqs-cloture
description: Clôture d'une session de travail sur GQS : met à jour le tableau de bord local, les pages web, decisions.md et la fiche d'étape, puis rend un rapport.
disable-model-invocation: true
---

# Clôture de session GQS

Lancé par Frédéric avec `/gqs-cloture`, à la fin d'une session qui a changé quelque chose. Propre à GQS : **ne lisez ni n'écrivez rien de Ladybug** (ni son tableau de bord, ni ses pages, ni ses skills).

Ce skill vaut feu vert pour **mettre à jour les documents listés ci-dessous**, rien d'autre : pas de build, pas de fusion de PR (Frédéric fusionne lui-même), pas de partage des pages (Frédéric s'en charge). Les modifications dans le dépôt passent par une branche, un diff montré à Frédéric, un commit `[Doc]`, puis sa PR.

## 1. Constater ce qui a changé
- `git status --short`, `git log --oneline -15`, `gh pr list --state all --limit 10`.
- Notez : étapes terminées ou commencées, PR ouvertes ou fusionnées, nouvelles décisions (D…), nombre de tests (dernier `mvnw verify`), problèmes ou idées apparus.
- Ne rien inventer : ce qui n'est pas vérifié se dit « non vérifié ».

## 2. Mettre à jour, dans cet ordre
1. **Fiche d'étape** `doc/etapes/Gx.md` et **`README.md`** : seulement si le comportement ou le mode d'emploi a changé.
2. **`decisions.md`** : nouvelles décisions, état des étapes, leçons.
3. **Tableau de bord local** `~/Documents/Claude/gqs/dashboard/` : modifiez les JSON de `donnees/data/gqs/` (`steps`, `decisions`, `health`, `tooling`, `ideas`, `journal`), puis `py ~/.claude/skills/dashboard-local/scripts/generer.py projet ~/Documents/Claude/gqs/dashboard`. Ne supprimez aucune donnée sans demander.
4. **Pages web** : sources et adresses dans `~/Documents/Claude/gqs/pages/` (`adresses.md`). Mettez à jour `dashboard.html` (étapes, santé, journal, chiffres), `accueil.html` (chiffres), `visite-guidee.html` et `cote-technique.html` si elles décrivent ce qui a changé, `liens.html` si un lien est nouveau. Republiez chaque page changée sur son slug (`edit_version`, `base_version` lue avec `get_artifact`). Les pages restent privées. Rester générique : pas de nom de client, pas d'autre projet nommé, aucune donnée privée.

## 3. Montrer et commiter
- Les changements du dépôt (étape 2, points 1 et 2) : montrez le diff à Frédéric et attendez son « vas-y » avant le commit (`[Doc] …`) et la PR vers `develop`.
- Si le dépôt n'a pas changé, ne créez ni branche ni commit.

## 4. Rapport
Un tableau, une ligne par document : `document → mis à jour / inchangé / non fait (pourquoi)`. Documents : fiche d'étape, README, decisions.md, tableau de bord local, et les cinq pages web (accueil, visite guidée, tableau de bord, côté technique, liens). Terminez par les liens des pages mises à jour et rappelez que leur partage reste à la main de Frédéric.
