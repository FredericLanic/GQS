---
name: gqs-nettoyage
description: Nettoyage à la main des branches GQS déjà fusionnées (local et GitHub) ; le nettoyage normal est automatique après chaque fusion. Seulement quand Frédéric tape /gqs-nettoyage.
disable-model-invocation: true
---

# Nettoyage des branches GQS

Lancé par Frédéric avec `/gqs-nettoyage`, après qu'il a fusionné une PR. Toutes les commandes se lancent depuis la racine du dépôt `GQS`.

Ce skill vaut feu vert pour **ces commandes seulement** : `git fetch`, `git switch develop`, `git pull --ff-only`, `git branch -d` et `git push origin --delete` sur des branches **fusionnées**. Rien d'autre : pas de branche nouvelle, pas de build, pas de commit, pas de fusion de PR (Frédéric fusionne lui-même).

## 1. Vérifier le dépôt
- `git status --short` : s'il reste des modifications non commitées, **arrêtez-vous** et listez-les. Ne rien écraser, ne rien remiser (`stash`).
- Revenez sur `develop` si besoin (`git switch develop`), puis `git fetch --prune` et `git pull --ff-only`. Si le `pull` échoue, arrêtez-vous.

## 2. Chercher les branches à supprimer
Une branche n'est supprimée que si **les trois** conditions sont vraies :
1. Son dernier commit est déjà dans `origin/develop` : `git branch --merged origin/develop` (locales) et `git branch -r --merged origin/develop` (distantes).
2. GitHub confirme une PR **fusionnée** pour elle : `gh pr list --state merged --head <branche> --json number,headRefOid`.
3. Pour la branche distante : son sommet est celui de la PR (`headRefOid`). Si elle a reçu des commits après la fusion, **ne pas la supprimer** et le signaler.

Jamais : `develop`, `main`, la branche courante, ni une branche sans PR fusionnée (une branche fusionnée à la main mais sans PR est seulement signalée).

## 3. Supprimer
- Locale : `git branch -d <branche>` (**jamais `-D`**). Si Git refuse, ne pas forcer : le dire à Frédéric.
- Distante : `git push origin --delete <branche>`.
- Un `git fetch --prune` final retire les références distantes déjà supprimées.

## 4. Rapport
Un court tableau : branche, locale (supprimée / absente / refusée), distante (supprimée / absente / gardée, pourquoi). Signalez aussi les branches **non fusionnées** qui restent (par exemple une branche de Dependabot en attente), sans y toucher.

## Automatique
Depuis la PR du skill, le nettoyage se fait **seul** après chaque fusion :
- **GitHub** supprime la branche distante à la fusion (réglage « Automatically delete head branches »).
- **Le hook Git `post-merge`** (`.githooks/`) supprime ensuite, après chaque `git pull` sur `develop`, les branches locales fusionnées dont la distante a disparu (`git branch -d`, jamais `-D`).
- À activer une fois par copie du dépôt : `git config core.hooksPath .githooks`.

Ce skill reste utile à la main : le réglage GitHub n'agit pas sur les branches déjà fusionnées avant lui, et le hook ne voit que celles dont la distante a disparu.
