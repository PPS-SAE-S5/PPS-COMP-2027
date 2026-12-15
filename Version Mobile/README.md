# PPS Championnat - version mobile 1.4 (Android / Kotlin)

Application Android du Championnat de France Pompiers de Parapente, organisé par le club Parapente Pays de Sault.\
Elle a les mêmes fonctions que la version PC (JavaFX) et partage sa base en ligne Supabase.

## Sommaire

- [Historique des versions](#historique-des-versions)
- [Nouveautés de la version 1.4](#nouveautés-de-la-version-14) · [Nouveautés de la version 1.3](#nouveautés-de-la-version-13) · [Nouveautés de la version 1.2](#nouveautés-de-la-version-12) · [Nouveautés de la version 1.0](#nouveautés-de-la-version-10)
- [Fonctionnalités](#fonctionnalités)
- [Lancer le projet](#lancer-le-projet)
- [Comptes](#comptes) · [Synchronisation en ligne](#synchronisation-en-ligne-supabase) · [Import et export Excel](#import-et-export-excel)
- [Sponsors](#sponsors) · [Catégories pompier / open](#catégories-pompier--open)
- [Structure](#structure) · [Différences avec la version PC](#différences-avec-la-version-pc)

## Historique des versions

La colonne « Base » est la version de la base de données du téléphone (Room). Quand elle change, la mise à jour
conserve les données du téléphone (sauf du passage de la version 1, qui recréait la base).
Les numéros 0.x regroupent les grandes étapes du projet ; ils ont été reconstitués à partir de l'historique du
projet et des migrations de la base. La version « 3.1 » du fichier de build précédent correspond à la version 0.9.

| Version | Base | Résumé |
|---|---|---|
| **0.1** | 1 | Application hors ligne : pilotes, épreuves paramétrables, saisie, classements |
| **0.2** | 2 | Synchronisation Supabase (fusion) et genre des pilotes |
| **0.3** | 2 | Synchronisation dans un sens précis, suppressions synchronisées, classements hommes / femmes |
| **0.4** | 3 | Planning, suivi des participants, duplication d'épreuve, accès invité, fiabilité de la synchronisation |
| **0.5** | 4 | Numéro de licence unique, « caserne » devenue « département » |
| **0.9** | 5 | Numéro de pilote et catégories pompier / open, comptes en ligne, historique des points, bandeaux, sponsors, PDF du planning |
| **0.99** | 6 | Historique des points envoyé en ligne |
| **1.0** | 6 | Import / export Excel, icône œil sur les mots de passe, correctifs de synchronisation et de connexion |
| **1.2** | 6 | Liaison Supabase intégrée à l'application (`local.properties`) : adresse et clé non modifiables, visibles par l'administrateur seulement |
| **1.3** | 6 | L'indicateur « état des données » du tableau de bord est retiré ; accès à la gestion des comptes et à la synchronisation verrouillés par rôle |
| **1.4** | 6 | L'import des pilotes lit directement l'export Excel du formulaire Google d'inscription |

### Version 0.1 - Application hors ligne
**Ajouts**
- Connexion par rôle, gestion des pilotes, épreuves paramétrables (variables, calcul par formule ou par barème de rang)
- Saisie des résultats, classement général et détail par épreuve
- Stockage local (SQLite / Room) : tout fonctionne sans internet

### Version 0.2 - Synchronisation Supabase
**Ajouts**
- Écran « Synchronisation en ligne » : URL et clé du projet, test de connexion, bouton « Synchroniser maintenant »
- Genre du pilote (homme / femme)
- Champs de synchronisation sur les données (identifiant en ligne, date de modification)

**Changements**
- La base passe en version 2 (pas de migration depuis la version 1 : elle est recréée)

### Version 0.3 - Synchronisation dans un sens précis
**Ajouts**
- Trois modes : « Base en ligne → application » (comme `git pull`), « Application → base en ligne » (comme `git push`) et « Fusionner » (sans suppression)
- Une suppression faite sur un appareil peut maintenant être propagée aux autres (pilotes, épreuves, inscriptions, résultats)
- Classements Général / Hommes / Femmes, avec rangs recalculés dans chaque groupe
- Messages d'erreur réseau clairs (pas de connexion, adresse invalide, délai dépassé, erreur renvoyée par Supabase)

**Changements**
- Confirmation avant une synchronisation qui supprime ; une base vide en face d'une base remplie est refusée
- Correction : la permission `INTERNET` manquait, l'application ne pouvait jamais joindre Supabase

### Version 0.4 - Planning et suivi
**Ajouts**
- **Planning des journées** : journées, ateliers du matin / de l'après-midi, épreuves, horaires, lieu, responsable, ordre de passage (synchronisé)
- **Suivi des participants** : total, rang et scores épreuve par épreuve
- **Duplication d'une épreuve** (variables et barème inclus, sans les résultats)
- **Accès invité** : « Non, je veux uniquement suivre le classement » ; un pilote arrive directement sur le classement
- Tableau de bord en trois sections, selon le rôle
- Base en version 3, avec une vraie migration (données conservées)

**Changements**
- La synchronisation automatique au démarrage devient une réception seule (rien n'est envoyé ni supprimé)
- Une épreuve modifiée gardait un nouvel identifiant et apparaissait en double après synchronisation : corrigé
- Une valeur vide en ligne était lue comme le texte « null » (département, genre, email) : corrigé
- Une épreuve sans variables en ligne ne vide plus celles du téléphone

### Version 0.5 - Pilotes
**Changements**
- Le numéro de licence devient unique (base en version 4)
- « Caserne » est renommée « département »

### Version 0.9 - Catégories, comptes en ligne, historique des points
**Ajouts**
- **Numéro de pilote** (dossard) et **catégorie pompier / open**, avec une règle des numéros open réglable (ex : `46, 100-199`)
- **Filtre de catégorie** dans les classements (toutes, pompiers, open) ; le filtre « Mixte » est renommé « Général »
- **Comptes en ligne** : vérification des comptes au démarrage (écran de chargement), chargement d'un compte à sa première connexion, création et suppression de compte avec la base en ligne
- **Historique des points** : chaque saisie, modification, disqualification ou recalcul, avec l'auteur, l'écart de points et le motif
- Disqualification / problème de sécurité (0 point) avec motif
- **Bandeaux et état des données** : scores et comptes « à envoyer », rectangle de couleur (vert / orange / rouge / gris) sur le tableau de bord (retiré en 1.3)
- **Sponsors** sur l'écran de connexion
- **Export du planning en PDF** (une journée, A4)
- **Liaison dès l'installation** via `local.properties` (valeurs par défaut, encore modifiables dans l'application ; devenues non modifiables en 1.2)
- Tous les champs d'un atelier sont obligatoires (créneau, horaires, lieu, responsable)

**Changements**
- Le chargement des données à chaque connexion remplace la case « synchronisation au démarrage »
- Les comptes ne sont plus reçus ni supprimés par la synchronisation complète
- Base en version 5

### Version 0.99 - Historique en ligne
**Ajouts**
- L'historique des points est enregistré en ligne (table `historique_points`) et reçu par les autres appareils
- Base en version 6

### Version 1.0 - Excel et correctifs
Voir « Nouveautés de la version 1.0 ».

### Version 1.2 - Liaison intégrée
**Changements**
- L'adresse du projet Supabase et la clé API sont intégrées à l'application (`local.properties`) et ne peuvent plus être saisies ni modifiées dans l'application
- Seul l'administrateur les voit, en lecture seule, dans l'écran « Synchronisation en ligne »
- Le bouton « Relier cet appareil à la base en ligne » ajouté en 1.0 est retiré de l'écran de connexion

Voir « Nouveautés de la version 1.2 ».

### Version 1.3 - Tableau de bord simplifié
**Changements**
- Le rectangle « état des données » (vert / orange / rouge / gris, avec « Données en retard ») est retiré du tableau de bord
- La gestion des comptes n'est ouverte qu'à l'administrateur, la synchronisation qu'à l'administrateur et au responsable de l'épreuve, même si une carte était ajoutée par erreur au tableau de bord

Voir « Nouveautés de la version 1.3 ».

### Version 1.4 - cette version
**Changements**
- Le tableau lu par l'import des pilotes est l'export Excel des réponses du **formulaire Google** d'inscription (le « Modèle Excel » de l'application a exactement ces colonnes)
- « Etes-vous pompier ? » (oui / non) donne la catégorie pompier / open
- Un rappel s'affiche sous le bouton d'import : remplir toutes les colonnes avant d'importer, notamment le numéro de dossard

Voir « Nouveautés de la version 1.4 ».

## Nouveautés de la version 1.4

### Changements
- **Le fichier d'import est l'export du formulaire Google.** Les pilotes s'inscrivent avec un formulaire Google ; l'association télécharge les réponses au format Excel (Google Sheets : Fichier > Télécharger > Microsoft Excel) et les importe directement. Aucun retraitement du tableau n'est nécessaire.
- **Le « Modèle Excel » de l'application** a exactement les colonnes de ce tableau (feuille « Réponses au formulaire 1 » et feuille « Aide »).
- **La colonne « Horodateur »**, générée par Google, est ignorée sans message.
- **« Etes-vous pompier ? »** : « oui » donne la catégorie pompier (championnat), « non » la catégorie open (hors championnat). Cette réponse l'emporte sur la règle des numéros open. Si la réponse est vide, la catégorie est déduite du numéro de dossard avec la règle des numéros open.
- **« Quel est votre année de naissance ? »** peut contenir une date complète (c'est le cas dans l'export Google) : l'année est retenue.
- **Rappel sous le bouton « Importer (Excel) »** : « Avant d'importer : remplissez toutes les colonnes de chaque ligne, notamment le numéro de dossard. »

### Le numéro de dossard
Il est vide dans les réponses du formulaire : l'association décide elle-même qui reçoit quel numéro, pour éviter les doublons, et le saisit dans le fichier **avant** l'import. L'application ne le fait pas à sa place et n'impose pas qu'il soit rempli : un pilote importé sans numéro est créé sans numéro. Elle vérifie en revanche l'unicité (voir « Import et export Excel »).

### Inchangé
L'import reste en deux temps : analyse et résumé, puis écriture après confirmation. Les anciens fichiers (colonnes « N° de licence », « Catégorie »…) restent lisibles. La base reste en version 6 : aucune migration.

### Version
- `versionName` 1.4 (`versionCode` 14).

## Nouveautés de la version 1.3

### Retiré
- **L'indicateur « état des données » du tableau de bord.** Il comparait la base du téléphone à la base en ligne et affichait « Données en retard » dès qu'elles différaient. Or une différence ne dit pas **de quel côté** est le changement : une suppression faite sur le téléphone affichait aussi « Données en retard », ce qui prêtait à confusion. Le rectangle et son détail n'existent plus, ainsi que le code de comparaison qui l'alimentait.

### Ajouts
- **Verrouillage par rôle dans la navigation** : l'écran « Gestion des comptes » ne s'ouvre que pour l'administrateur, et l'écran « Synchronisation en ligne » que pour l'administrateur et le responsable de l'épreuve. Les cartes du tableau de bord étaient déjà limitées à ces rôles ; ce verrou protège aussi si une carte était ajoutée par erreur.

### Inchangé : qui synchronise, et où
Voir « Synchronisation en ligne > Qui synchronise, et où ». Le bouton de synchronisation de l'écran « Saisie des résultats » (rappel « à envoyer ») est conservé.

### Version et données
- `versionName` 1.3 (`versionCode` 13). La base reste en version 6 : aucune migration, les données du téléphone sont conservées.

## Nouveautés de la version 1.2

### Changements
- **Liaison avec la base en ligne intégrée** : l'adresse du projet Supabase et la clé publique sont lues dans `local.properties` au moment de la compilation (fichier fourni dans le projet, voir « Synchronisation en ligne »). L'application est reliée dès l'installation, sans rien saisir.
- **Adresse et clé non modifiables** : aucun écran ne permet plus de les saisir ou de les changer. Une valeur saisie dans une version précédente est effacée au premier lancement, car elle aurait pris le pas sur la configuration intégrée.
- **Visibles par l'administrateur seulement**, en lecture seule, dans l'écran « Synchronisation en ligne » (la clé est masquée, l'icône œil l'affiche). Le responsable de l'épreuve utilise cet écran sans voir ces valeurs. Le bénévole n'y a pas accès : il synchronise depuis l'écran de saisie.
- **Écran de connexion** : le bouton « Relier cet appareil à la base en ligne » de la version 1.0 est retiré (il n'existait pas en 0.99). Si l'application a été compilée sans `local.properties`, un message court demande de contacter l'administrateur.
- **Messages d'erreur** : ils ne conseillent plus de vérifier l'adresse du projet, puisque personne ne peut la changer.
- **Synchronisation** : l'administrateur et le responsable gardent les trois boutons (Base en ligne → application, Application → base en ligne, Fusionner) et le test de connexion. Rien d'autre ne change.

### Pour changer de projet Supabase
Une personne chargée de la maintenance modifie les deux lignes de `local.properties`, puis recompile l'application (`Build > Rebuild Project`). Il n'y a pas d'autre moyen.

### Version et données
- `versionName` 1.2 (`versionCode` 12). La base reste en version 6 : aucune migration, les données du téléphone sont conservées.

## Nouveautés de la version 1.0

### Ajouts
- **Import des pilotes depuis Excel** (écran « Gestion des pilotes », bouton « Importer (Excel) »). Un résumé est affiché avant l'écriture : pilotes à créer, à mettre à jour, déjà à jour, lignes ignorées avec leur raison. Le bouton « Modèle Excel » fournit un fichier prêt à remplir. Détails dans « Import et export Excel ».
- **Export des classements en Excel** (écran « Classements », bouton « Excel ») : classement général et détail de chaque épreuve, avec les filtres choisis à l'écran.
- **Connexion d'un appareil neuf** : si l'appareil n'est pas relié à la base en ligne, l'écran de connexion propose « Relier cet appareil à la base en ligne » (adresse du projet et clé), sans avoir besoin de se connecter d'abord avec `admin`. Une fois relié, la connexion en cours se poursuit automatiquement. **Retiré en 1.2** : la liaison est désormais intégrée à l'application.
- **Icône « œil »** dans tous les champs de mot de passe pour afficher ou masquer la saisie.

### Corrections
- **La première synchronisation échouait, la deuxième réussissait.** Le premier appel après une période d'inactivité est lent (résolution DNS, connexion sécurisée, réveil du projet Supabase gratuit) et dépassait le délai de 8 secondes du test de connexion. Le test laisse maintenant plus de temps et retente une fois en cas de problème réseau. Une vraie réponse d'erreur du serveur (clé refusée, table absente) n'est pas retentée. L'adresse et la clé collées sont aussi nettoyées : espaces et retours à la ligne retirés, `https://` ajouté si absent, `/rest/v1` final retiré, préfixe `Bearer` retiré.
- **Écran de connexion d'un appareil neuf.** L'ancien message affirmait « une connexion Internet est nécessaire » alors que le téléphone était connecté : la vraie cause était l'absence de liaison avec la base en ligne, et le seul moyen de la configurer demandait de se connecter avec `admin`. Il y a maintenant deux causes, deux messages courts (appareil non relié, base en ligne injoignable), et le bouton de liaison ci-dessus (retiré en 1.2, la liaison étant intégrée). Les messages de l'écran de connexion sont plus courts et affichés sans gras.
- **Vérification des exigences déjà remplies.** Un atelier ne peut pas être enregistré sans créneau, horaires, lieu et responsable (la vérification est dans `Repository.sauverAtelier`, un champ vide ou composé d'espaces est refusé). Le filtre de classement s'appelle « Général » (et non plus « Mixte »), et les catégories pompier / open filtrent par numéro de pilote.

### Version et données
- `versionName` 1.0 (`versionCode` 10). La base reste en version 6 : aucune migration, les données du téléphone sont conservées.

## Fonctionnalités

- **Écran de chargement** : au démarrage, l'application vérifie les comptes du téléphone avec la base en ligne (voir « Comptes »). Sans réseau, elle démarre quand même et l'écran de connexion explique pourquoi les comptes n'ont pas été vérifiés.
- **Liaison avec la base en ligne intégrée** : l'adresse et la clé Supabase viennent de `local.properties` à la compilation ; elles ne sont ni saisies ni modifiables dans l'application, et seul l'administrateur peut les voir (lecture seule).
- **Mots de passe** : une icône en forme d'œil, à droite du champ, affiche ou masque la saisie.
- **Accès invité** : le bouton "Non, je veux uniquement suivre le classement" ouvre le classement en lecture seule avec le compte `invité` (rôle Pilote). Le bouton de retour le déconnecte.
- **Chargement des données à la connexion** : après chaque connexion réussie, invité compris, le téléphone récupère les nouveautés de la base en ligne. Rien n'est envoyé ni supprimé, et les comptes ne sont pas concernés. En cas d'échec, un message le signale et on travaille avec les données du téléphone.
- **Sponsors** sur l'écran de connexion (voir « Sponsors »).
- **Tableau de bord** en trois sections : Préparer la compétition, Pendant la compétition, Administration. Seules les cartes autorisées pour le rôle s'affichent. Il n'y a pas d'indicateur d'état des données.
- **Gestion des pilotes** (administrateur et responsable de l'épreuve) : licence, numéro de pilote (dossard), catégorie pompier ou open, nom, prénom, département, poids, email, année de naissance, genre. Les pilotes peuvent être **importés depuis un fichier Excel** (voir « Import et export Excel »).
- **Épreuves paramétrables** : variables à saisir, calcul par formule (exp4j) ou par barème de rang, options "afficher le classement" et "compte au général". Une épreuve peut être dupliquée avec ses variables et son barème, sans ses résultats.
- **Planning des journées** : journée, ateliers du matin ou de l'après-midi, épreuves, avec horaires, lieu, responsable et ordre de passage. Tous les champs d'un atelier sont obligatoires, comme sur PC. L'administrateur et le responsable de l'épreuve modifient le planning, le bénévole et le comité le consultent.\
Le bouton "Exporter la journée en PDF" crée le planning de la journée affichée au format A4 ; Android demande où enregistrer le fichier.
- **Saisie des résultats** : formulaire généré selon l'épreuve, case "disqualifié / problème de sécurité" (0 point) et motif facultatif, conservé dans l'historique des points.\
Un bandeau en haut de l'écran indique si des scores saisis sur le téléphone n'ont pas encore été envoyés (rouge pâle) ou si tout est envoyé (vert pâle). Son bouton "Synchroniser les scores" reçoit les scores des autres appareils puis envoie ceux du téléphone, sans toucher au reste des données.
- **Classements** : général et détail par épreuve, avec un filtre Général / Hommes / Femmes et un filtre de catégorie (toutes, pompiers, open). Un pilote inscrit sans résultat obtient 0 point. Le bouton "Excel" exporte les classements affichés (voir « Import et export Excel »).
- **Suivi des participants** : recherche d'un pilote, total de points, rang et scores épreuve par épreuve (administrateur, responsable, bénévole).
- **Historique des points** (administrateur et comité des pilotes) : chaque saisie, modification, disqualification ou recalcul du barème, avec l'auteur, l'écart de points et le motif. Lecture seule, filtres par épreuve et par pilote.\
L'historique est enregistré en ligne (table `historique_points`, voir plus bas) : chaque appareil envoie ses lignes avec "Synchroniser les scores" ou une synchronisation complète, et reçoit celles des autres à la connexion, à l'ouverture de l'écran et avec "Actualiser".
- **Gestion des comptes** (administrateur) : créer, activer ou désactiver, changer le mot de passe, supprimer. Le compte `admin` ne peut être ni supprimé ni désactivé. Le compte `invité` n'apparaît pas dans cet écran. Un bandeau et son bouton "Envoyer les comptes" envoient en ligne les comptes créés ou modifiés sur le téléphone.
- **Stockage local** (SQLite / Room) : l'application fonctionne sans internet.
- **Synchronisation complète avec Supabase** (administrateur et responsable de l'épreuve), voir plus bas.
- Messages d'erreur en français.

## Lancer le projet

1. Installer **Android Studio** (version récente, JDK 17 inclus)
2. `File > Open`, puis choisir le dossier `parapente-pps-android`
3. Attendre la synchronisation Gradle (internet nécessaire la première fois)
4. Brancher un téléphone Android avec le débogage USB activé, ou créer un émulateur, puis cliquer sur ▶ Run
5. Pour obtenir un fichier installable : `Build > Build Bundle(s) / APK(s) > Build APK(s)`

Configuration : Android 8.0 (API 26) minimum, cible API 34, `versionName` 1.2

La base locale est en **version 6**. La mise à jour depuis la version 4 ou 5 garde les données du téléphone : elle ajoute le numéro de pilote, la catégorie, l'état "à envoyer" des scores, des comptes et des lignes d'historique, et la table de l'historique des points. Les scores déjà présents sont marqués "à envoyer" ; les renvoyer ne crée pas de doublon en ligne.\
Seule une base en version 1 est recréée. Par précaution, lancez "Application → base en ligne" avant d'installer une mise à jour.

## Comptes

Les comptes ne sont jamais reçus ni supprimés par la synchronisation complète. Ils suivent les mêmes règles que sur PC :

- **Au démarrage**, le compte `invité` est recréé s'il manque. Puis les comptes du téléphone sont comparés à la table `utilisateurs` en ligne :
  - un compte absent en ligne est supprimé du téléphone, sauf `invité`, `admin` et les comptes créés ici et pas encore envoyés
  - un compte modifié en ligne plus récemment est mis à jour sur le téléphone
  - si la table en ligne est vide, rien n'est supprimé
- **À la connexion**, un compte qui n'est pas encore sur le téléphone est cherché en ligne. Si le mot de passe correspond, il est copié sur le téléphone. Il faut donc Internet pour la première connexion d'un compte sur un appareil.
- **Création** : quand la synchronisation est configurée, Internet est nécessaire. L'identifiant doit être libre sur le téléphone et en ligne, sans tenir compte des majuscules. Le compte est ensuite envoyé avec le bouton "Envoyer les comptes". Il est ajouté en ligne seulement si l'identifiant est toujours libre ; sinon il reste en attente et un message demande de le supprimer ou de le recréer sous un autre nom.
- **Suppression** : le compte est supprimé en ligne d'abord, puis sur le téléphone. Sans réseau, rien n'est supprimé, sinon le compte serait recopié à sa prochaine connexion ; on peut le désactiver en attendant. La table `utilisateurs` doit autoriser la suppression (règle RLS `DELETE`), sinon un message le signale.

Les comptes sont envoyés avec leur mot de passe haché (SHA-256), comme sur la version PC. C'est un choix volontaire pour un outil interne au club.

## Synchronisation en ligne (Supabase)

L'application utilise la même base Supabase que la version PC. Les tables se créent avec le script `Base-de-donnees/schema.sql` du dépôt (éditeur SQL de Supabase).

### Qui synchronise, et où

| Rôle | Où synchroniser | Adresse et clé |
|---|---|---|
| Administrateur | Écran « Synchronisation en ligne » (trois modes + test de connexion) | Visibles, en lecture seule |
| Responsable de l'épreuve | Écran « Synchronisation en ligne » (trois modes + test de connexion) | Non visibles |
| Bénévole | Bouton de synchronisation de l'écran « Saisie des résultats » : envoie les scores qu'il a saisis | Non visibles |

- L'écran « Gestion des comptes » est réservé à l'administrateur (il a son propre bouton pour envoyer les comptes).
- Aucun indicateur ne dit si les données du téléphone sont « en retard » : une différence avec la base en ligne ne permet pas de savoir de quel côté est le changement. L'administrateur et le responsable synchronisent depuis l'écran dédié quand ils le souhaitent.

### Liaison intégrée à l'application

L'adresse du projet et la clé API publique sont **intégrées à l'application** au moment de la compilation. Elles sont lues dans le fichier `local.properties`, à la racine de ce dossier (fichier fourni avec le projet) :

```
supabase.url=https://xxxxxxxx.supabase.co
supabase.anonKey=sb_publishable_...
```

- Un téléphone est relié à la base en ligne dès l'installation : aucune saisie, ni sur l'écran de connexion ni ailleurs.
- **Personne ne peut modifier ces deux valeurs dans l'application**, pas même l'administrateur. Pour utiliser un autre projet Supabase, une personne chargée de la maintenance modifie `local.properties` puis recompile (`Build > Rebuild Project`).
- Pour des raisons de sécurité, **seul l'administrateur peut voir** l'adresse et la clé : l'écran « Synchronisation en ligne » les affiche en lecture seule (la clé est masquée, l'icône œil l'affiche). Le responsable de l'épreuve voit le même écran sans ces deux valeurs. Le bénévole n'a pas accès à cet écran, mais utilise le bouton de synchronisation de l'écran de saisie.
- Une adresse ou une clé saisie à la main dans une version précédente est effacée au premier lancement : elle aurait pris le pas sur la configuration intégrée.
- Les valeurs de `local.properties` sont nettoyées à la lecture : espaces et retours à la ligne retirés, `https://` ajouté si absent, `/rest/v1` final retiré, préfixe `Bearer` retiré.
- La clé est la clé **publique** (anon / publishable) du projet, celle prévue pour être embarquée dans une application. Elle reste lisible dans l'APK : ne diffusez l'APK qu'aux membres de l'organisation, et ne publiez pas `local.properties` dans un dépôt public.
- Si le fichier est absent ou vide à la compilation, l'application affiche « Cette installation n'est pas reliée à la base en ligne. Contactez l'administrateur de l'application. »
- Le test de connexion laisse jusqu'à 25 secondes au premier essai et retente une fois en cas de problème réseau : le premier appel après une période d'inactivité est souvent lent.

Dans l'écran « Synchronisation en ligne » (administrateur et responsable de l'épreuve) :
1. Consultez l'adresse et la clé en lecture seule (administrateur seulement)
2. Cliquez sur "Tester la connexion"
3. Choisissez le sens :
   - "Base en ligne → application" (comme `git pull`) : le téléphone devient identique à la base en ligne
   - "Application → base en ligne" (comme `git push`) : la base en ligne devient identique au téléphone
   - "Fusionner" : échange dans les deux sens, sans rien supprimer

   Les deux premiers modes suppriment ce qui n'existe plus de l'autre côté (pilotes, épreuves, inscriptions, résultats, planning) et demandent une confirmation. Ils ne suppriment aucun compte.\
   Pour supprimer une donnée partout : supprimez-la sur un appareil et lancez "Application → base en ligne", puis "Base en ligne → application" sur les autres appareils.

La case "synchronisation au démarrage" des versions précédentes n'existe plus : le chargement à chaque connexion la remplace.

**Historique des points en ligne** : la table `historique_points` se crée une fois avec le script `supabase_historique_points.sql` de ce dossier (éditeur SQL de Supabase). Ses règles d'accès n'autorisent que la lecture et l'ajout : une ligne ne peut être ni modifiée ni supprimée. Les lignes sont rapprochées par leur `uuid` ; une ligne déjà présente n'est ni renvoyée ni dupliquée, et aucun mode de synchronisation n'en supprime. Tant que la table n'existe pas en ligne, les synchronisations continuent et affichent un avertissement.

Les pilotes sont rapprochés par numéro de licence, les inscriptions et les résultats par couple pilote + épreuve : une même donnée créée sur deux appareils avant leur première synchronisation ne produit pas de doublon.\
En cas de conflit, la modification la plus récente est conservée. Un numéro de pilote reçu déjà attribué à un autre pilote du téléphone n'est pas appliqué.

## Import et export Excel

Les fichiers Excel sont lus et écrits par le code de l'application (`service/Xlsx.java`), sans bibliothèque supplémentaire : aucune dépendance à ajouter dans Gradle. Seul le format **.xlsx** est accepté. Un ancien fichier .xls doit être enregistré en « Classeur Excel (.xlsx) » dans Excel.

### Importer des pilotes
Écran « Gestion des pilotes » > « Importer (Excel) ». Le fichier à importer est l'**export Excel des réponses du formulaire Google** d'inscription. Le bouton « Modèle Excel » enregistre un fichier qui a exactement les mêmes colonnes (feuille « Réponses au formulaire 1 » avec les en-têtes, feuille « Aide »).

**Sous le bouton d'import, un rappel demande de remplir toutes les colonnes de chaque ligne avant d'importer, notamment le numéro de dossard** (voir plus bas).

- Seule la **première feuille** du classeur est lue. Les lignes de titre au-dessus de l'en-tête sont ignorées (l'en-tête est cherché dans les 15 premières lignes).
- Les titres de colonnes sont reconnus sans tenir compte des accents, des majuscules ni de la ponctuation. Les questions du formulaire (« Quel est votre nom ? ») et des titres courts (« Nom », « Dossard », « Sexe »…) sont acceptés.

| Colonne du formulaire | Obligatoire | Règle |
|---|---|---|
| Horodateur | - | Générée par Google, ignorée |
| Quel est votre numéro de licence ? | oui | Identifie le pilote : un pilote déjà présent avec cette licence est mis à jour |
| Quel est votre nom ? / prénom ? | oui | |
| Numéro de dossard | à remplir avant l'import | Entier positif, unique. S'il est vide, le pilote est créé sans numéro |
| Etes-vous pompier ? | non | « oui » = pompier (championnat), « non » = open (hors championnat). Cette réponse l'emporte sur la règle des numéros open. Si elle est vide, la catégorie est déduite du numéro de dossard avec la règle des numéros open |
| Quel est votre département | non | Texte libre |
| Quel est votre poids | non | Nombre, la virgule est acceptée |
| Quel est votre email ? | non | Texte libre |
| Quel est votre année de naissance ? | non | Année sur 4 chiffres, ou date complète (l'année est retenue) |
| Quel est votre genre ? | non | Homme (H, M) ou Femme (F) |

- **Le numéro de dossard est attribué par l'association.** Il est vide dans les réponses du formulaire ; l'association le saisit dans le fichier avant l'import, pour éviter les doublons. L'application ne l'impose pas : elle affiche seulement le rappel ci-dessus.
- **Rien n'est écrit avant confirmation.** Une fenêtre résume le fichier : pilotes à créer, à mettre à jour, déjà à jour, et les lignes ignorées avec leur raison (licence, nom ou prénom manquant, valeur invalide, réponse « pompier » non reconnue, doublon dans le fichier, numéro de dossard déjà attribué).
- Une **cellule vide ne modifie jamais** la valeur d'un pilote déjà enregistré.
- Le numéro de pilote reste unique. En cas de conflit, le pilote qui a déjà ce numéro le garde ; sinon la première ligne du fichier l'emporte. Deux pilotes peuvent échanger leurs numéros dans le même fichier.
- L'import est fait en une seule transaction : tout ou rien. Les nouveaux pilotes sont inscrits aux épreuves actives, comme à la création depuis l'écran.

### Exporter les classements
Écran « Classements » > « Excel ». Android demande où enregistrer le fichier (Téléchargements, Drive…). Le nom est de la forme `classement_general_toutes-categories_2026-12-06.xlsx`.

- Feuille « Classement général » : rang, numéro, pilote, département, genre, catégorie, points de chaque épreuve qui compte au général, total.
- Une feuille par épreuve dont le classement est affiché : rang, pilote, valeurs saisies, points, disqualifié.
- Les filtres choisis à l'écran (Général / Hommes / Femmes, catégorie) sont appliqués et rappelés en haut de chaque feuille. Les points sont de vrais nombres, utilisables dans Excel.

## Sponsors

Le format est celui de `sponsors.csv` sur PC : une ligne `nom;logo` par sponsor (séparateur `;`, ou `,`), lignes vides, commentaires `#` et ligne d'en-tête ignorés.

- La liste livrée avec l'application est dans `app/src/main/assets/sponsors/` (`sponsors.csv` et les logos). La modifier demande de recompiler l'application.
- Sur un téléphone, le fichier `Android/data/com.pps.parapente/files/sponsors.csv` remplace la liste livrée, avec ses logos dans le dossier `files/sponsors/` à côté. Un fichier vide masque les sponsors. Ce dossier est accessible en branchant le téléphone à un ordinateur.
- Un logo introuvable est remplacé par le nom du sponsor. Sans aucun sponsor, la zone n'est pas affichée.

## Catégories pompier / open

La règle des numéros "open" se règle dans l'écran des pilotes (carte "Catégories pompier / open"), par exemple `46, 100-199`. C'est l'équivalent du fichier `categories.properties` de la version PC, enregistré sur le téléphone.\
À la saisie du numéro de pilote, la catégorie est proposée selon cette règle ; elle reste modifiable. Changer la règle ne modifie pas les pilotes déjà enregistrés.

## Structure

```
app/src/main/java/com/pps/parapente/
├── MainActivity.kt
|
├── data/      Room (entités, DAO, base, migrations), Repository : logique métier (calculs, historique des points,
|              classements, planning, comptes), sponsors, réglages
|
├── service/   Comptes au démarrage et à la connexion, création et suppression de compte, chargement des données,
|              bandeaux de synchronisation (rappel des scores et comptes à envoyer), export PDF du planning,
|              Excel : Xlsx.java (lecture / écriture .xlsx), ImportPilotes.java (analyse d'un import),
|              ImportPilotesExcel.kt et ExportClassement.kt (liaison avec Android)
|
├── sync/      Synchronisation Supabase (SyncConfig, SupabaseClient, SyncService, RapportSync), comptes en ligne
|
└── ui/        Jetpack Compose : thème, composants, navigation, et screens/ (un fichier par écran)

app/src/main/assets/sponsors/   Liste des sponsors et logos livrés avec l'application
local.properties                Adresse et clé publique Supabase, intégrées à la compilation (fichier fourni)
```

Les fichiers `Xlsx.java` et `ImportPilotes.java` sont écrits en Java, sans dépendance Android : leur code ne dépend que de Java, ce qui permet de le vérifier sur un ordinateur avec de vrais fichiers Excel. Le reste de l'application est en Kotlin.

## Différences avec la version PC

- Les données sont dans le stockage privé de l'application, pas dans un dossier `PPS_local`.
- Le PDF du planning, le modèle d'import et l'export Excel des classements sont enregistrés à l'emplacement choisi dans Android (Téléchargements, Drive…) au lieu d'être ouverts directement.
