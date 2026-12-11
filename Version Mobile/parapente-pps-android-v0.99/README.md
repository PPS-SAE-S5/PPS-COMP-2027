# PPS Championnat - version mobile 3.1 (Android / Kotlin)

Application Android du Championnat de France Pompiers de Parapente, organisé par le club Parapente Pays de Sault.\
Elle a les mêmes fonctions que la version PC (JavaFX) et partage sa base en ligne Supabase.

## Fonctionnalités

- **Écran de chargement** : au démarrage, l'application vérifie les comptes du téléphone avec la base en ligne (voir « Comptes »). Sans réseau, elle démarre quand même et l'écran de connexion explique pourquoi les comptes n'ont pas été vérifiés.
- **Accès invité** : le bouton "Non, je veux uniquement suivre le classement" ouvre le classement en lecture seule avec le compte `invité` (rôle Pilote). Le bouton de retour le déconnecte.
- **Chargement des données à la connexion** : après chaque connexion réussie, invité compris, le téléphone récupère les nouveautés de la base en ligne. Rien n'est envoyé ni supprimé, et les comptes ne sont pas concernés. En cas d'échec, un message le signale et on travaille avec les données du téléphone.
- **Sponsors** sur l'écran de connexion (voir « Sponsors »).
- **Tableau de bord** en trois sections : Préparer la compétition, Pendant la compétition, Administration. Seules les cartes autorisées pour le rôle s'affichent.\
Sous le nom du compte, un rectangle de couleur donne l'état des données, recalculé à chaque arrivée sur le tableau de bord. Un appui affiche le détail :
  - vert : rien à envoyer, rien de plus récent en ligne
  - orange : des scores ou des comptes saisis ici attendent d'être envoyés
  - rouge : la base en ligne contient des données plus récentes que le téléphone (se déconnecter puis se reconnecter les charge). Le rouge l'emporte sur l'orange.
  - gris : comparaison impossible (synchronisation non configurée ou base en ligne injoignable)
- **Gestion des pilotes** (administrateur et responsable de l'épreuve) : licence, numéro de pilote (dossard), catégorie pompier ou open, nom, prénom, département, poids, email, année de naissance, genre.
- **Épreuves paramétrables** : variables à saisir, calcul par formule (exp4j) ou par barème de rang, options "afficher le classement" et "compte au général". Une épreuve peut être dupliquée avec ses variables et son barème, sans ses résultats.
- **Planning des journées** : journée, ateliers du matin ou de l'après-midi, épreuves, avec horaires, lieu, responsable et ordre de passage. Tous les champs d'un atelier sont obligatoires, comme sur PC. L'administrateur et le responsable de l'épreuve modifient le planning, le bénévole et le comité le consultent.\
Le bouton "Exporter la journée en PDF" crée le planning de la journée affichée au format A4 ; Android demande où enregistrer le fichier.
- **Saisie des résultats** : formulaire généré selon l'épreuve, case "disqualifié / problème de sécurité" (0 point) et motif facultatif, conservé dans l'historique des points.\
Un bandeau en haut de l'écran indique si des scores saisis sur le téléphone n'ont pas encore été envoyés (rouge pâle) ou si tout est envoyé (vert pâle). Son bouton "Synchroniser les scores" reçoit les scores des autres appareils puis envoie ceux du téléphone, sans toucher au reste des données.
- **Classements** : général et détail par épreuve, avec un filtre Général / Hommes / Femmes et un filtre de catégorie (toutes, pompiers, open). Un pilote inscrit sans résultat obtient 0 point.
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

Configuration : Android 8.0 (API 26) minimum, cible API 34, `versionName` 3.1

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

L'application utilise la même base Supabase que la version PC. Les tables se créent avec le script `Base-de-donnees/schema.sql` du dépôt (éditeur SQL de Supabase).\
**Liaison dès l'installation** : ajoutez ces deux lignes dans `local.properties`, à la racine de ce dossier (Android Studio crée le fichier), avant de compiler :

```
supabase.url=https://xxxxxxxx.supabase.co
supabase.anonKey=sb_publishable_...
```

L'application compilée est alors reliée à la base en ligne sans rien saisir : un bénévole peut se connecter avec son compte dès le premier lancement. Ce fichier ne doit pas être versionné. La clé reste lisible dans l'APK : ne diffusez l'APK qu'aux membres de l'organisation.\
Sans ces lignes, l'administrateur saisit l'URL et la clé dans l'écran "Synchronisation en ligne" (connexion avec `admin` / `admin123`, compte toujours présent sur le téléphone), puis relance l'application. Une valeur saisie dans cet écran remplace celle de `local.properties`.

Dans cet écran :
1. Collez l'URL du projet et la clé API publique, puis enregistrez.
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
|              bandeaux de synchronisation, état des données, export PDF du planning
|
├── sync/      Synchronisation Supabase (SyncConfig, SupabaseClient, SyncService, RapportSync), comptes en ligne,
|              comparaison avec la base en ligne
|
└── ui/        Jetpack Compose : thème, composants, navigation, et screens/ (un fichier par écran)

app/src/main/assets/sponsors/   Liste des sponsors et logos livrés avec l'application
```
supprimer la message de afficher si les donne sont en retard


## Différences avec la version PC

- Les données sont dans le stockage privé de l'application, pas dans un dossier `PPS_local`.
- Le PDF du planning est enregistré à l'emplacement choisi dans Android (Téléchargements, Drive…) au lieu d'être ouvert directement.
