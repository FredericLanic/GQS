# W4e : l'inscription et le quota

Date : 01/01/2027. Cinquième des six étapes des comptes du site (décisions D73, D80, D81 et D82). Terminée : PR 100 (quota),
101 (pannes provoquées par un dépôt) et 102 (inscription), fusionnées.

## Objectif
Pouvoir s'inscrire sur le site, sans qu'un compte puisse occuper la file à lui seul.

## PR 1 : le quota
Aucun compte utilisateur ne peut encore être créé : le quota est en place avant l'inscription.

- **Cœur** : `RequestQuota` (3 demandes en attente, 10 ajouts sur 24 heures), donné par `Requester` au seul utilisateur ;
  `QuotaExceededException`.
- **Base** : les deux comptes sont lus dans la transaction de l'ajout. Pas de migration.
- **Site** : le formulaire est redonné avec le message du quota (`QUOTA_REACHED`, 429).

### Limites
- Une demande supprimée avant d'avoir été prise par le worker ne compte plus dans les 10 ajouts.
- Les dates sont comparées à la seconde près.
- Plusieurs comptes peuvent encore remplir les 100 places communes de la file.

### Vérifications
- Build complet (`mvnw clean verify`, 01/01/2027, Windows, 18 min) : réussi, 1174 tests, 0 échec, 6 sautés ; seuils de
  couverture atteints.
- Relecture `gqs-reviewer` : remarques reprises avant ce build.
- Pas d'essai à la main sur le site.

## Correction avant l'inscription : les pannes provoquées par un dépôt (D81)
Trouvé en vérifiant le quota : un build qui finit avec le code 125 passait pour une panne de Docker.

- **Bac à sable** : le conteneur d'une étape n'est plus lancé avec `--rm` ; devant un code 125, `docker container inspect`
  dit si l'étape s'est bien terminée ainsi, puis le conteneur est supprimé.
- **Quota** : une demande déjà prise compte encore après sa suppression (migration `V6__demandes_retirees.sql`).
- **File** : une demande sans résultat après 5 prises passe en échec.
- Redémarrer le site et le worker avec les nouveaux jars : la base passe en version 6.

### Limites
- Une longue panne de réseau ou 5 arrêts du worker abandonnent aussi une demande saine.
- L'abandon ne s'écrit pas dans le terminal : il se voit dans la liste des demandes.
- Les demandes déjà prises 5 fois avant cette version sont abandonnées à leur prise suivante.
- D'autres pannes restent provocables (durée du clone dépassée) : au plus 5 prises pour chacun des 10 ajouts par jour.
- Pas d'essai avec un vrai dépôt piégé : le code 125 est essayé avec un vrai conteneur.

### Vérifications
- Build complet (`mvnw clean verify`, 01/01/2027, Windows) : cœur, adaptateurs et ligne de commande réussis ; dans le
  site, un essai de la limite de connexion a échoué (`makesTheVisitorWaitAfterTooManyAttempts`, sensible à la lenteur du
  poste). Les essais du site relancés (`mvnw verify`, 9 min) passent. En tout 1181 tests, 6 sautés ; seuils de couverture
  atteints.
- Relecture `gqs-reviewer` : remarques reprises avant ce build.

## PR 2 : l'inscription (D82)
- **Cœur** : `SignUp` crée un utilisateur, jamais un administrateur ; `LoginThrottle` compte les inscriptions à part (5
  libres puis attente doublée jusqu'à 1 h).
- **Site** : page `/signup`, liée depuis la connexion ; elle prévient que l'application doit accepter le SHA-256, puis
  mène à l'activation du TOTP. Pas de migration.

### Limites
- La limite est commune à tous : un programme qui insiste retarde les vrais nouveaux. Elle laisse une quarantaine de
  comptes le premier jour, puis 24 par jour.
- « Ce nom de compte est déjà pris » révèle qu'un compte existe.
- Un compte jamais activé garde son nom ; à traiter en W4f.
- Avant une ouverture publique (W5) : HTTPS, limite par adresse IP, disque du bac à sable (D58), gVisor. D'ici là, le
  site n'écoute que ce poste.

### Vérifications
- Build complet (`mvnw clean verify`, 01/01/2027, Windows, 16 min) : réussi, 1190 tests, 0 échec, 6 sautés ; seuils de
  couverture atteints.
- Ajouté après ce build : un essai de deux inscriptions simultanées du même nom, lancé avec les autres essais du
  registre des comptes (5 sur 5).
- Relecture `gqs-reviewer` : remarques reprises avant ce build, sauf une : un formulaire d'inscription expiré renvoie
  vers la connexion, comme les autres formulaires.
- Essai à la main (01/01/2027, site et base jetables, codes calculés dans le navigateur et non par un téléphone) :
  confirmation différente refusée, compte créé, TOTP activé, codes de secours montrés, liste des demandes, nom déjà pris
  refusé. Règle du nom remise en forme ensuite, page revue.
- CI de la PR 102 (Linux) : réussie, 1190 tests, 0 échec, 4 sautés. Même total que le build Windows d'avant l'essai ajouté :
  cet écart d'un essai n'est pas expliqué.

## Suite
W4f : la gestion du compte et la désactivation, dont les comptes jamais activés qui gardent leur nom.
