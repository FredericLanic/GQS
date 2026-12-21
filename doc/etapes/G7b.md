# G7b : les contrôles de sécurité en plus de Sonar

Date : 22/12/2026. Étape en trois PR, une par outil (D14) : G7b-1 Gitleaks, G7b-2 Trivy, G7b-3 SpotBugs avec Find
Security Bugs. Cette fiche est la fiche de départ : rien n'est codé.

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

## Choix à trancher avant le code de G7b-1
1. Un secret trouvé : verdict **refusé**, ou seulement signalé ? (Proposé : refusé, comme une couverture sous 80 %.)
2. Où chercher : tout le dépôt, ou seulement `src/` ? (Proposé : tout le dépôt, car D2 juge tout le code ; un secret dans
   un fichier de configuration est le cas le plus courant.)
3. Gitleaks regarde l'historique Git ? (Proposé : non, le clone n'est pas copié avec `.git` ; une limite à écrire.)

## Pour G7b-2 (plus tard)
La base des vulnérabilités de Trivy demande un téléchargement : chargée à l'avance par une étape à part, ou téléchargée
au besoin par un conteneur avec un réseau limité. À décider avec elle.

## Limites déjà connues
- Gitleaks ne voit que les secrets au format connu (G3), pas un mot de passe quelconque.
- Un rapport d'outil ne vient jamais du dépôt analysé : GQS lance l'outil lui-même (parade de I08 pour ces contrôles).
