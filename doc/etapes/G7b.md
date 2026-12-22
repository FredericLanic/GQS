# G7b : les contrôles de sécurité en plus de Sonar

Date : 22/12/2026. Étape en trois PR, une par outil (D14) : G7b-1 Gitleaks, G7b-2 Trivy, G7b-3 SpotBugs avec Find
Security Bugs. G7b-1 (Gitleaks) est codée et vérifiée en local (PR en attente de fusion) ; G7b-2 et G7b-3 restent à faire.

## Objectif
Sonar Community ne suffit pas pour la sécurité (essai G3). Le verdict doit aussi juger les secrets, les bibliothèques
vulnérables et les failles du code Java, chacun par un `QualityCheck` (G8a).

## Modèle à suivre : l'analyse Sonar (D28 à D31)
- Un conteneur de confiance, image fixée par empreinte, mise à jour à la main.
- Les sources d'origine viennent du clone figé, copiées sans `.git` dans un volume neuf (D29) ; le volume du build n'est
  monté qu'en lecture seule.
- Un réseau fermé : rien d'autre que ce dont l'outil a besoin.
- Aucun jeton dans ces conteneurs ; l'adaptateur est dans `gqs-adapters`, le contrôle dans `gqs-core` (qui ne dépend que
  du JDK).
- Le dépôt analysé est une donnée : ses fichiers sont lus avec méfiance, rien n'en est exécuté hors du bac à sable.

## Découpage
| PR | Outil | Lit | Contrôle |
|---|---|---|---|
| G7b-1 | Gitleaks | sources d'origine du clone | `global / secrets` : aucun secret trouvé |
| G7b-2 | Trivy | `pom.xml`, `package-lock.json` | `global / libraries` : aucune vulnérabilité critique ou haute |
| G7b-3 | SpotBugs + Find Security Bugs | classes du build, en lecture seule | `java / security` : aucun problème de sécurité |

Chaque PR : branche depuis `develop`, `gqs-reviewer` avant le `verify` complet, couverture de 80 % par classe,
documentation en commit `[Doc]` (README, cette fiche, `decisions.md`).

## Choix de Frédéric pour G7b-1 (22/12/2026)
1. Un secret trouvé : verdict **refusé**, ou seulement signalé ? (Proposé : refusé, comme une couverture sous 80 %.)
2. Où chercher : tout le dépôt, ou seulement `src/` ? (Proposé : tout le dépôt, car D2 juge tout le code ; un secret dans
   un fichier de configuration est le cas le plus courant.)
3. Gitleaks regarde l'historique Git ? (Proposé : non, le clone n'est pas copié avec `.git` ; une limite à écrire.)

## G7b-1 : ce qui a été fait (D42)
- `gqs-core` : port `SecretScanner`, `SecretFinding`, `SecretFindings` et le contrôle `SecretCheck` (`global / secrets`).
- `gqs-adapters`, paquet `gitleaks` : conteneur de confiance (image Gitleaks 8.30.1 fixée par empreinte, sans réseau,
  sans droit, sans jeton), copie des sources sans `.git`, `.gitleaks.toml` ni `.gitleaksignore`, rapport « règle, fichier,
  ligne » sans le secret, verdict tiré du code de sortie (0, 2, autre = panne).
- `gqs-cli` : le contrôle s'ajoute avant le verdict, ligne « Secrets : … » à l'écran, panne = « non évalué ».
- ArchUnit : Sonar et Gitleaks ne se connaissent pas ; Gitleaks ne voit pas le jeton Sonar.

## Vérifications
- `gqs-reviewer` : deux relectures, corrections faites (messages d'échec sans texte du dépôt ou de Docker, conteneur de
  copie durci, tests ajoutés).
- Essai à la main et test réel avec le vrai Gitleaks : un dépôt qui tente de cacher ses secrets (`.gitleaks.toml`,
  `.gitleaksignore`, `gitleaks:allow`) est refusé ; un dépôt propre donne le code 0.
- `mvnw verify` complet : 431 tests (core 139, adapters 205 dont 5 sautés, cli 87), couverture de 80 % par classe tenue.
- Essai réel sur Ladybug (22/12/2026, commit `745ca76`) : publiable, code 0, cinq contrôles verts, « Secrets : aucun trouvé », Gitleaks en 13 secondes.
- Pas vu en réel : un secret trouvé (seulement dans les tests avec le vrai Gitleaks).

## Nettoyage : le nombre de fichiers copiés
Le contrôle `secrets` dit combien de fichiers ont été copiés pour Gitleaks (« N fichiers copiés pour la recherche »,
à l'écran et dans le JSON). Une copie de zéro fichier, ou un nombre illisible, rend le contrôle « non évalué » : une
copie qui a échoué en silence ne passe plus pour un dépôt propre. Tests : 441 (core 142, adapters 210 dont 5 sautés,
cli 89), `verify` complet vert.

## Limites de G7b-1
- La liste d'oublis par défaut de Gitleaks laisse passer `node_modules`, `package-lock.json`, `yarn.lock`, `go.sum`,
  `pnpm-lock.yaml` et les images (essai du 22/12/2026).
- Archives, binaires et historique Git ne sont pas lus ; un secret au format inconnu n'est pas vu.
- Le nombre de fichiers copiés compte les lignes de `find` : un nom de fichier avec retour à la ligne le gonfle un peu. Les fichiers que Gitleaks laisse de côté sont comptés comme copiés.
- L'image n'est pas suivie par Dependabot : empreinte à mettre à jour à la main, avec un essai sur un faux secret.
- `AnalyseCommand` prend 7 arguments et `GqsCommand.commandLine` 8 : un objet « outils d'analyse » sera à prévoir avec
  Trivy et SpotBugs.

## Pour G7b-2 (plus tard)
La base des vulnérabilités de Trivy demande un téléchargement : chargée à l'avance par une étape à part, ou téléchargée
au besoin par un conteneur avec un réseau limité. À décider avec elle.

## Limites déjà connues
- Gitleaks ne voit que les secrets au format connu (G3), pas un mot de passe quelconque.
- Un rapport d'outil ne vient jamais du dépôt analysé : GQS lance l'outil lui-même (parade de I08 pour ces contrôles).
