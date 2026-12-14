# Cahier de tests (version PC)

> Ce document décrit **comment** la logique métier de l'application PC est testée : environnement, stratégie, cas de tests et limites connues. L'architecture et la logique métier sont décrites dans le [Document technique](https://github.com/PPS-SAE-S5/PPS-COMP-2027/tree/main/Documentation).
>
> **Version 2 (Sprint 4)** : ce cahier couvre les tests unitaires des services, les tests des DAO sur une base H2 en mémoire et les tests des classes utilitaires de l'application PC (JUnit 5 et Mockito).

## Sommaire

- [Objectif et périmètre](#1-objectif-et-périmètre)
- [Environnement](#2-environnement)
- [Lancer les tests](#3-lancer-les-tests)
- [Stratégie de test](#4-stratégie-de-test)
- [Mise en place et fonctions utilitaires](#5-mise-en-place-et-fonctions-utilitaires)
- [Synthèse par classe](#6-synthèse-par-classe)
- [Cas de tests](#7-cas-de-tests)
- [Limites connues et suite](#8-limites-connues-et-suite)

---

## 1. Objectif et périmètre

Ce cahier permet de vérifier que les règles de calcul des points, les validations, les classements, le planning, l'export PDF et la persistance en base fonctionnent, et de détecter rapidement les régressions après chaque modification du code.

| | Éléments |
|---|---|
| **Testé (services)** | `CalculService`, `ClassementService`, `EpreuveService`, `PiloteService`, `PlanningService`, `SuiviParticipantService`, `AuthService`, `ExportPdfService`, `ChargementDonneesService`, `CreationCompteService`,`RappelSynchroService`, `SuppressionCompteService`, `VerificationCompteService` |
| **Testé (DAO)** | `EpreuveDAO`, `HistoriqueDAO`, `InscriptionDAO`, `PiloteDAO`, `PlanningDAO`, `ResultatDAO`, `UtilisateurDAO`, `DatabaseManager` (dossier de données) |
| **Testé (utilitaires)** | `CategorieConfig`, `MessageErreurUtil`, `PdfSimple`, `SecuriteUtil` `SessionManager`, `MessageDemarrage`, `Xlsx`, `SponsorConfig` |
| **Testé (modèle)** | `HistoriquePoint`, `Pilote`, `Resultat`, `Categorie`, `TypeActionPoints`, `FiltreGenre`, `FiltreCategorie`, `Role`, `Creneau`, `Sponsor` |
| **Testé (synchronisation)** | `SupabaseClient`, `SyncConfig`, `RapportSync`, `ComparaisonBase`, `CompteDistant`, `ComptesSupabase`|
| **Non testé pour le moment** | `SyncService` (logique de synchronisation Supabase), contrôleurs JavaFX, `SceneManager`, application mobile |

## 2. Environnement

| Outil | Version | Rôle |
|---|---|---|
| Java | release 17 (JDK 24) | Langage |
| Maven | 3.x | Compilation et lancement des tests |
| JUnit Jupiter | 5.10.2 | Écriture et exécution des tests |
| Mockito | 5.18.0 | Faux objets (DAO simulés, classes statiques) |
| H2 | version du `pom.xml` | Base en mémoire pour les tests de DAO |
| Maven Surefire | 3.5.4 | Plugin d'exécution des tests |

> Mockito 5.18.0 est nécessaire avec le JDK 24 : la version 5.11.0 échoue avec l'erreur « Java 24 (68) is not supported ».

## 3. Lancer les tests

Depuis le dossier `Version PC/parapente-pps` (celui qui contient le `pom.xml`) :

```
mvn test                                          # tous les tests
mvn -Dtest=CalculServiceTest test                 # une seule classe
mvn -Dtest=CalculServiceTest#formuleSimple test   # une seule méthode
mvn -Dtest=*DAOTest test                          # tous les tests de DAO
mvn -Dtest='com.pps.parapente.sync.*Test' test    # tous les tests du package sync
```

Résultat attendu : `BUILD SUCCESS`, `Failures: 0, Errors: 0` (2 test sont ignorés : voir PL-12). Les avertissements Mockito sur l'agent Java sont sans conséquence.

Les tests sont dans `src/test/java/com/pps/parapente/`, dans le même package que la classe testée (`service`, `dao`, `util`, `model`, `sync`), et ne sont jamais inclus dans l'application livrée.

## 4. Stratégie de test

Les services créent leurs DAO avec `new` dans leurs champs : sans précaution, chaque test ouvrirait la vraie base H2. Les tests de services utilisent donc des **faux DAO** (Mockito `mockConstruction`), sans modifier le code de production. Les DAO, eux, sont testés séparément sur une vraie base H2 en mémoire.

| Technique | Utilisée pour |
|---|---|
| `mockConstruction` | Remplacer les DAO (et `ClassementService`) créés avec `new` à l'intérieur des services |
| `mockStatic` | Remplacer les classes statiques (`SecuriteUtil`, `SessionManager`) dans `AuthServiceTest` ; rediriger `DatabaseManager.getConnection()` vers la base en mémoire dans les tests de DAO |
| Base H2 en mémoire | Tests de DAO : chaque test travaille sur une base neuve créée avec le vrai `schema.sql` (classe `DaoTestBase`). Le dossier `data/` n'est jamais touché |
| `ArgumentCaptor` et `verify` | Contrôler ce qui est réellement envoyé au DAO (bénévole, pilote, ordre des appels) |
| Faux objets du modèle (`mock(Pilote.class)`, etc.) | Construire rapidement des données dans `ClassementServiceTest`, `SuiviParticipantServiceTest` et `ExportPdfServiceTest` |
| `@TempDir` | Écrire de vrais fichiers PDF dans un dossier temporaire (`ExportPdfServiceTest`) |
| `@Disabled` | Mettre de côté un test qui décrit un bug connu (PL-12) |
| Aucun mock | Méthodes statiques de `PlanningService` (validation des horaires), `CategorieConfig`, `MessageErreurUtil` et génération réelle des PDF de `ExportPdfService` |

| | Détail |
|---|---|
| **Ce que ça prouve** | Services : si la base renvoie ces données, la logique métier produit le bon résultat (calculs, validations, tris, formats). DAO : le SQL et le schéma réels fonctionnent (contraintes d'unicité, relecture des données, JSON des valeurs, cascades) |
| **Ce que ça ne prouve pas** | Que les services et les DAO fonctionnent bien ensemble (les services sont testés avec de faux DAO), ni le comportement de l'interface JavaFX, ni la synchronisation Supabase |

## 5. Mise en place et fonctions utilitaires

### Tests de services

| Élément | Rôle |
|---|---|
| `setUp` (`@BeforeEach`) | Active `mockConstruction` sur les DAO du service testé, **puis** crée le service et récupère le faux DAO (`constructed().get(0)`) |
| `tearDown` (`@AfterEach`) | Ferme les interceptions pour ne pas fausser les autres tests |
| `epreuveBareme(cle, sens, points...)` | `CalculServiceTest` : construit une épreuve BAREME (id 1). `sens` : DESC (plus grand gagne) ou ASC (plus petit gagne). Le 1er montant est le rang 1 |
| `resultat(piloteId, valeurs, disqualifie)` | `CalculServiceTest` : construit le résultat d'un pilote sur l'épreuve 1, points à 0 au départ |
| `epreuveFormule(formule)` | `CalculServiceTest` : construit une épreuve FORMULE (id 1) |
| `pilote`, `epreuve`, `resultat`, `inscrits`, `resultats` | `ClassementServiceTest` : remplissent les listes lues par les faux DAO (pilotes, épreuves, résultats, inscriptions) |
| `filtreGenreQuiAccepte(pilotes...)` | `ClassementServiceTest` : faux filtre de genre qui n'accepte que les pilotes donnés |
| `pilote`, `epreuve`, `resultat`, `valeurs`, `ligneClassement`, `inscrit` | `SuiviParticipantServiceTest` : construisent les données lues par les faux DAO et par le faux `ClassementService` |
| Méthodes « accesseurs » | `SuiviParticipantServiceTest` : regroupent les appels aux getters de `SuiviParticipant` et `LigneSuivi`, pour n'avoir qu'un endroit à adapter si ces classes changent |
| `atelierValide()`, `journee(nom)` | `PlanningServiceTest` : atelier complet (matin, 08:00-10:30) et journée simple |
| `journee`, `atelier`, `autreCreneau`, `nombrePages`, `assertPdfValide` | `ExportPdfServiceTest` : construisent les données et vérifient le PDF (en-tête `%PDF-`, fin `%%EOF`, nombre de pages) |

### Tests de DAO

| Élément | Rôle |
|---|---|
| `ouvrirBaseEnMemoire` (`@BeforeEach`) | `DaoTestBase` : ouvre une base H2 en mémoire au nom unique, redirige `DatabaseManager.getConnection()` vers elle, puis crée le schéma |
| `creerSchema` | Exécute le vrai `/db/schema.sql` ; les données initiales (comptes par défaut) sont facultatives |
| `fermerBase` (`@AfterEach`) | Ferme l'interception et la connexion |
| `nouveauPilote(licence, nom)` | Crée et enregistre un pilote (prénom Jean, genre H, catégorie POMPIER) |
| `nouvelleEpreuve(nom)` | Crée et enregistre une épreuve FORMULE (formule `x`, DESC, active) |
| `resultat(pilote, epreuve, points, disqualifie)` | `HistoriqueDAOTest` : construit un résultat (saisi par `saisie.defaut`) |
| `fermerSession` (`@AfterEach`) | `HistoriqueDAOTest` : déconnecte l'utilisateur de `SessionManager` pour ne pas fausser les autres tests |
| `uneLigne()` | `HistoriqueDAOTest` : vérifie qu'une seule ligne d'historique existe et la renvoie |

### Tests d'utilitaires

| Élément | Rôle |
|---|---|
| `reinitialiser` (`@AfterEach`) | `CategorieConfigTest` : remet la règle statique à vide pour ne pas polluer les autres tests |
| `definirRegle(...)` | `CategorieConfigTest` : injecte la règle sans lire (ni créer) le fichier `data/categories.properties` |

Chaque test repart d'un état vierge : les tests sont indépendants.

## 6. Synthèse par classe

| Classe testée | Fichier de test | Tests | Ce qui est vérifié |
|---|---|---|---|
| `AuthService` | `AuthServiceTest` | 5 | Connexion, déconnexion, erreurs |
| `CalculService` | `CalculServiceTest` | 16 | Formules, barème (tri, rangs, cas limites), enregistrement |
| `ClassementService` | `ClassementServiceTest` | 12 | Classement général et par épreuve, règle « inscrit sans résultat = 0 point », filtres genre et catégorie |
| `EpreuveService` | `EpreuveServiceTest` | 18 | Validation, création, mise à jour, duplication |
| `PiloteService` | `PiloteServiceTest` | 18 | Validation de la fiche pilote, inscription aux épreuves actives |
| `PlanningService` | `PlanningServiceTest` | 36 | Horaires, champs obligatoires, journées, ateliers |
| `SuiviParticipantService` | `SuiviParticipantServiceTest` | 24 | Détail par pilote : statuts, total, rang, formatage des valeurs |
| `ExportPdfService` | `ExportPdfServiceTest` | 18 | Nom de fichier, génération et pagination du PDF, écriture du fichier |
| `EpreuveDAO` | `EpreuveDAOTest` | 9 | Enregistrement et relecture, paramètres et barème, ordre, annulation en cas d'erreur |
| `HistoriqueDAO` | `HistoriqueDAOTest` | 19 | Journalisation (saisie, modification, disqualification, recalcul, suppression), motif, auteur, lecture du plus récent au plus ancien, libellé de catégorie |
| `InscriptionDAO` | `InscriptionDAOTest` | 8 | Inscription sans doublon, épreuves actives, lecture par pilote ou par épreuve |
| `PiloteDAO` | `PiloteDAOTest` | 10 | Création, relecture, unicité licence et numéro, tri |
| `PlanningDAO` | `PlanningDAOTest` | 12 | Journées, ateliers, affectation des épreuves, suppressions |
| `ResultatDAO` | `ResultatDAOTest` | 8 | Enregistrement, mise à jour sans doublon, relecture des valeurs JSON |
| `UtilisateurDAO` | `UtilisateurDAOTest` | 10 | Comptes, activation, mot de passe, unicité, lien avec un pilote |
| `DatabaseManager` | `DatabaseManagerTest` | 2 | Dossier de données,URL de la base |
| `CategorieConfig` | `CategorieConfigTest` | 22 | Lecture de la règle, déduction de la catégorie, description |
| `MessageErreurUtil` | `MessageErreurUtilTest` | 29 | Traduction des erreurs techniques en messages lisibles, ordre des règles |
| `PdfSimple` | `PdfSimpleTest` | 56 | Couleurs, mesure et découpe du texte, pages, dessin (texte, rectangles, ligne, image), structure du PDF (xref, `/Length`), métadonnées |
| `SecuriteUtil` | `SecuriteUtilTest` | 9 | Hachage SHA-256 : vecteurs connus, format, UTF-8, entrées limites |
| `SessionManager` | `SessionManagerTest` | 7 | Connexion, déconnexion, remplacement de l'utilisateur, `null` |
| `HistoriquePoint` | `HistoriquePointTest` | 13 | Écart de points, formatage, phrase du journal |
| Énumérations du modèle | `EnumsModelTest` | 13 | `Categorie`, `TypeActionPoints`, `FiltreGenre`, `FiltreCategorie`, libellés de `Role` et `Creneau` |
| `Pilote` | `PiloteTest` | 5 | Valeurs par défaut, âge, nom complet, `toString` |
| `Resultat` | `ResultatTest` | 3 | Valeurs par défaut, état « avant » de l'historique |
| `RapportSync` | `RapportSyncTest` | 7 | Avertissements, compteurs, section « Suppressions » |
| `SyncConfig` | `SyncConfigTest` | 7 | Sauvegarde et relecture de `data/sync.properties`, configuration valide, format de date |
| `SupabaseClient` | `SupabaseClientTest` | 13 | Requêtes GET, POST (upsert, insertion), DELETE, en-têtes, erreurs HTTP |
| `Xlsx` | `XlsxTest` | 2 | Écriture puis relecture d'un classeur, fichier invalide |
| `ImportPilotesService` | `ImportPilotesServiceTest` | 2 | Lecture de l'année de naissance, colonnes obligatoires |
| `SponsorConfig` | `SponsorConfigTest` | 8 |  |
| `MessageDemarrage` | `MessageDemarrageTest` | 2 |  |
| `ComparaisonBase` | `ComparaisonBaseTest` | 9 |  |
| `CompteDistant` | `CompteDistantTest` | 4 |  |
| `ComptesSupabase` | `ComptesSupabaseTest` | 7 |  |
| **Total** | | **494** |  |

Nombres issus de la dernière exécution de `mvn test`, à mettre à jour après chaque ajout.

## 7. Cas de tests

Les identifiants sont uniques dans tout le cahier, avec un préfixe par classe : AU, CS, CL, ES, PS, PL, SP, EX (services) ; DE, DI, DP, DL, DR, DU, DM (DAO) ; CC, ME, PD, SU, SE, XL (utilitaires) ; DH, HP, EM, PI, RE (historique et modèle) ; RS, SC, SB (synchronisation) ; IM (import Excel).

### Classe `AuthServiceTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| AU-01 | `seConnecter` | Identifiants valides | Identifiant `alice`, mot de passe `secret123` | Utilisateur retourné, session ouverte une seule fois | Réussi |
| AU-02 | `seConnecter` | Identifiant inconnu | Identifiant `inconnu`, mot de passe `secret123` | Optional vide, pas de hachage, pas de session | Réussi |
| AU-03 | `seConnecter` | Mot de passe erroné | Identifiant `alice`, mot de passe `mauvais` | Optional vide, pas d'ouverture de session | Réussi |
| AU-04 | `seConnecter` | Erreur SQL | Identifiant `alice`, DAO déclenchant une `SQLException` | `SQLException` propagée, pas de session | Réussi |
| AU-05 | `seDeconnecter` | Déconnexion | Appel de `seDeconnecter()` | Appelle `SessionManager.deconnecter()` une seule fois | Réussi |

### Classe `CalculServiceTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| CS-01 | `evaluerFormule` | Formule valide | `100 - temps*2 + nbrBalises*10`, temps=5, nbrBalises=3 | 120 | Réussi |
| CS-02 | `evaluerFormule` | Formule vide ou null | `"  "`, `null` | `IllegalArgumentException` | Réussi |
| CS-03 | `evaluerFormule` | Variable inconnue | `x + y`, seul x fourni | Exception | Réussi |
| CS-04 | `recalculerBareme` | Tri DESC | barème 100/80/60, distances 10, 30, 20 | 30→100, 20→80, 10→60 | Réussi |
| CS-05 | `recalculerBareme` | Tri ASC | barème 100/80, temps 50 et 20 | 20→100, 50→80 | Réussi |
| CS-06 | `recalculerBareme` | Disqualifié sans rang | disqualifié à 99, normal à 10 | 0 et 100 | Réussi |
| CS-07 | `recalculerBareme` | Résultat sans valeur clé | un avec `temps` seul, un avec `distance` | 0 et 100 | Réussi |
| CS-08 | `recalculerBareme` | Au-delà du barème | barème 100/50, 3 pilotes | 3e pilote : 50 | Réussi |
| CS-09 | `recalculerBareme` | Barème vide | aucun palier | 0 point | Réussi |
| CS-10 | `recalculerBareme` | Valeur clé vide ou null | `" "`, `null` | `IllegalStateException` | Réussi |
| CS-11 | `recalculerBareme` | Mauvais mode | épreuve FORMULE | `IllegalStateException` | Réussi |
| CS-12 | `calculerEtEnregistrerFormule` | `age` et `poidsPilote` | `distance + age + poidsPilote`, 30 ans, 80 kg, distance 10 | 120, pilote et bénévole enregistrés | Réussi |
| CS-13 | `calculerEtEnregistrerFormule` | Pilote sans poids ni année | pilote vide, distance 10 | 10 | Réussi |
| CS-14 | `calculerEtEnregistrerFormule` | Disqualifié sans évaluer | formule invalide, disqualifié | 0 point, pas d'exception | Réussi |
| CS-15 | `calculerEtEnregistrerFormule` | Mauvais mode | épreuve BAREME | `IllegalStateException` | Réussi |
| CS-16 | `enregistrerValeurBareme` | Enregistrer puis recalculer | pilote 7, distance 12 | saisie à 0 point, puis relecture des résultats | Réussi |

### Classe `ClassementServiceTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| CL-01 | `calculerClassementGeneral` | Somme, tri et rangs | 3 pilotes, 2 épreuves : E1 a=10, b=30, c=20 ; E2 a=5, b=10, c=40 | c=60 (rang 1), b=40 (rang 2), a=15 (rang 3) | Réussi |
| CL-02 | `calculerClassementGeneral` | Inscrit sans résultat | a a 25 points, b est inscrit sans résultat | b : total 0 et 0 point pour l'épreuve ; a est 1er | Réussi |
| CL-03 | `calculerClassementGeneral` | Pilote non inscrit | b non inscrit mais a un résultat de 99 | total 0, aucune épreuve comptée pour b | Réussi |
| CL-04 | `calculerClassementGeneral` | Épreuves ignorées | une épreuve inactive, une hors général, une normale (10 points chacune) | total 10, seule l'épreuve normale est comptée | Réussi |
| CL-05 | `calculerClassementGeneral` | Inscrit disparu | inscrits 1 et 999, le pilote 999 n'existe plus | 999 ignoré sans erreur, 1 ligne | Réussi |
| CL-06 | `calculerClassementGeneral` | Aucune donnée | aucun pilote, aucune épreuve | liste vide | Réussi |
| CL-07 | `calculerClassementGeneral` | Filtre de genre | 1 homme (100), 2 femmes (20 et 30), filtre « femmes » | 2 lignes, la femme à 30 est rang 1, l'autre rang 2 | Réussi |
| CL-08 | `calculerClassementGeneral` | Filtre de catégorie | pompier (10) et open (20), filtre acceptant le pompier | 1 seule ligne : le pompier | Réussi |
| CL-09 | `calculerClassementGeneral` | Erreur SQL | `PiloteDAO` qui lève une `SQLException` | `SQLException` propagée | Réussi |
| CL-10 | `calculerClassementEpreuve` | Tri et pilote associé | a=10, b=30, c=20 | ordre b, c, a ; pilote rattaché à chaque résultat | Réussi |
| CL-11 | `calculerClassementEpreuve` | Filtre de genre | homme (50), femme (10), filtre « femmes » | seul le résultat de la femme | Réussi |
| CL-12 | `calculerClassementEpreuve` | Épreuve sans résultat | aucun résultat | liste vide | Réussi |

### Classe `EpreuveServiceTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| ES-01 | `listerToutes` | Délégation au DAO | 2 épreuves renvoyées par le DAO | la même liste | Réussi |
| ES-02 | `supprimer` | Délégation au DAO | id 7 | `EpreuveDAO.supprimer(7)` appelé | Réussi |
| ES-03 | `creer` | Épreuve Formule valide | « Vitesse », FORMULE, `x * 2` | enregistrée, puis tous les pilotes inscrits | Réussi |
| ES-04 | `creer` | Épreuve Barème valide | « Précision », BAREME, clé `temps`, barème 10/8 | enregistrée, puis tous les pilotes inscrits | Réussi |
| ES-05 | `creer` | Nom null | nom `null` | `IllegalArgumentException`, ni enregistrement ni inscription | Réussi |
| ES-06 | `creer` | Nom blanc | nom `"   "` | `IllegalArgumentException`, rien enregistré | Réussi |
| ES-07 | `creer` | Formule manquante | mode Formule, formule `" "` | `IllegalArgumentException` dont le message contient « formule » | Réussi |
| ES-08 | `creer` | Valeur clé manquante | mode Barème, valeur clé `null` | `IllegalArgumentException`, rien enregistré | Réussi |
| ES-09 | `creer` | Barème vide | mode Barème, aucun palier | `IllegalArgumentException`, rien enregistré | Réussi |
| ES-10 | `mettreAJour` | Mise à jour valide | épreuve Formule valide | délégué au DAO, aucune nouvelle inscription | Réussi |
| ES-11 | `mettreAJour` | Mise à jour invalide | nom vide | `IllegalArgumentException`, DAO non appelé | Réussi |
| ES-12 | `dupliquer` | Épreuve introuvable | id 99 inexistant | `IllegalStateException`, rien créé | Réussi |
| ES-13 | `dupliquer` | Copie des champs | épreuve « Précision » | copie « Précision (copie) » avec mêmes description, mode, formule, clé, sens et indicateurs ; passe par `creer` et inscrit les pilotes | Réussi |
| ES-14 | `dupliquer` | Ordre de la copie | ordres existants 1, 5 et 3 | ordre de la copie = 6 | Réussi |
| ES-15 | `dupliquer` | Copie en profondeur | un paramètre `temps` (obligatoire, ordre 3) et un barème de 2 paliers | nouvelles instances, mêmes valeurs | Réussi |
| ES-16 | `dupliquer` | Nom déjà pris | « Précision (copie) » existe, puis « Précision (copie 2) » aussi | « Précision (copie 2) », puis « Précision (copie 3) » | Réussi |
| ES-17 | `dupliquer` | Casse ignorée | « PRÉCISION (COPIE) » existe | « Précision (copie 2) » | Réussi |
| ES-18 | `dupliquer` | Erreur SQL | DAO qui lève une `SQLException` | `SQLException` propagée | Réussi |

### Classe `PiloteServiceTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| PS-01 | `listerTous` | Délégation au DAO | un pilote renvoyé par le DAO | la même liste | Réussi |
| PS-02 | `supprimer` | Délégation au DAO | id 5 | `PiloteDAO.supprimer(5)` appelé | Réussi |
| PS-03 | `creer` | Pilote valide | licence `LIC-001`, Dupont, Jean, numéro 7 | enregistré, puis inscrit aux épreuves actives (dans cet ordre) | Réussi |
| PS-04 | `creer` | Numéro de pilote absent | numéro `null` | accepté | Réussi |
| PS-05 | `creer` | Borne basse du numéro | numéro 1 | accepté | Réussi |
| PS-06 | `creer` | Licence null | licence `null` | `IllegalArgumentException` (message « licence »), DAO non appelé | Réussi |
| PS-07 | `creer` | Licence blanche | licence `"   "` | `IllegalArgumentException` (message « licence ») | Réussi |
| PS-08 | `creer` | Nom null | nom `null` | `IllegalArgumentException` (message « nom ») | Réussi |
| PS-09 | `creer` | Nom vide | nom `""` | `IllegalArgumentException` (message « nom ») | Réussi |
| PS-10 | `creer` | Prénom null | prénom `null` | `IllegalArgumentException` (message « prénom ») | Réussi |
| PS-11 | `creer` | Prénom blanc | prénom espace + tabulation | `IllegalArgumentException` (message « prénom ») | Réussi |
| PS-12 | `creer` | Numéro de pilote 0 | numéro 0 | `IllegalArgumentException` (message « numéro de pilote ») | Réussi |
| PS-13 | `creer` | Numéro de pilote négatif | numéro -3 | `IllegalArgumentException` (message « numéro de pilote ») | Réussi |
| PS-14 | `creer` | Échec de l'enregistrement | DAO qui lève une `SQLException` | exception propagée, aucune inscription | Réussi |
| PS-15 | `creer` | Échec de l'inscription | inscription qui lève une `SQLException` | exception propagée | Réussi |
| PS-16 | `mettreAJour` | Mise à jour valide | pilote valide | délégué au DAO, sans nouvelle inscription | Réussi |
| PS-17 | `mettreAJour` | Pilote invalide | nom vide | `IllegalArgumentException`, DAO non appelé | Réussi |
| PS-18 | `mettreAJour` | Numéro négatif | numéro -1 | `IllegalArgumentException`, DAO non appelé | Réussi |

### Classe `PlanningServiceTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| PL-01 | `heureValide` | Formats valides | `00:00`, `08:00`, `12:30`, `19:59`, `23:59` | vrai | Réussi |
| PL-02 | `heureValide` | Espaces ignorés | `"  08:00 "` | vrai | Réussi |
| PL-03 | `heureValide` | Formats invalides | `null`, vide, blanc, `8:00`, `24:00`, `08:60`, `0800`, `08h00`, `ab:cd`, `08:00:00` | faux | Réussi |
| PL-04 | `erreursHoraires` | Horaires cohérents | `08:00` et `10:30` | aucune erreur | Réussi |
| PL-05 | `erreursHoraires` | Espaces tolérés | `" 08:00 "` et `" 10:30 "` | aucune erreur | Réussi |
| PL-06 | `erreursHoraires` | Début invalide | `8h` et `10:30` | 1 erreur citant « début » et la valeur `8h` | Réussi |
| PL-07 | `erreursHoraires` | Fin invalide | `08:00` et `25:00` | 1 erreur citant « fin » et la valeur `25:00` | Réussi |
| PL-08 | `erreursHoraires` | Deux heures invalides | `xx` et `yy` | 2 erreurs, pas d'erreur d'ordre | Réussi |
| PL-09 | `erreursHoraires` | Fin égale au début | `09:00` et `09:00` | erreur d'ordre des horaires | Réussi |
| PL-10 | `erreursHoraires` | Fin avant le début | `14:00` et `09:30` | erreur d'ordre des horaires | Réussi |
| PL-11 | `erreursHoraires` | Une minute d'écart | `09:00` et `09:01` | aucune erreur | Réussi |
| PL-12 | `erreursHoraires` | Valeur null | `null` et `10:30` | 1 erreur de format, sans exception (aujourd'hui : `NullPointerException`) | Réussi |
| PL-13 | `champsObligatoiresManquants` | Atelier complet | atelier valide | liste vide | Réussi |
| PL-14 | `champsObligatoiresManquants` | Atelier vide | `new Atelier()` | les 7 champs, dans l'ordre du formulaire (nom, journée, créneau, début, fin, lieu, responsable) | Réussi |
| PL-15 | `champsObligatoiresManquants` | Nom blanc | nom `"   "` | seul le nom est signalé | Réussi |
| PL-16 | `champsObligatoiresManquants` | Journée invalide | identifiant de journée 0, puis -1 | seule la journée est signalée | Réussi |
| PL-17 | `champsObligatoiresManquants` | Créneau null | créneau `null` | seul le créneau est signalé | Réussi |
| PL-18 | `champsObligatoiresManquants` | Horaires, lieu, responsable | début `null`, fin vide, lieu blanc, responsable `null` | début, fin, lieu et responsable signalés | Réussi |
| PL-19 | `messageChampsManquants` | Un seul champ | `lieu` | « L'atelier ne peut pas être enregistré : le champ « lieu » est obligatoire. » | Réussi |
| PL-20 | `messageChampsManquants` | Plusieurs champs | `lieu`, `responsable` | phrase d'introduction suivie d'une liste à puces | Réussi |
| PL-21 | `creerJournee` | Journée valide | nom `"  Finale  "` | nom nettoyé (« Finale »), puis DAO appelé | Réussi |
| PL-22 | `creerJournee` | Nom invalide | nom `null`, puis `"   "` | `IllegalArgumentException`, DAO non appelé | Réussi |
| PL-23 | `mettreAJourJournee` | Mise à jour valide | nom `" Qualifs "` | nom nettoyé (« Qualifs »), puis délégation | Réussi |
| PL-24 | `mettreAJourJournee` | Nom vide | nom `""` | `IllegalArgumentException`, DAO non appelé | Réussi |
| PL-25 | `creerJournee` | Erreur SQL | DAO qui lève une `SQLException` | `SQLException` propagée | Réussi |
| PL-26 | `creerAtelier` | Atelier valide avec espaces | nom, heures, lieu et responsable entourés d'espaces | tous les champs nettoyés, puis DAO appelé | Réussi |
| PL-27 | `creerAtelier` | Un champ manquant | lieu vide | `IllegalArgumentException` avec le message dédié au lieu, DAO non appelé | Réussi |
| PL-28 | `creerAtelier` | Plusieurs champs manquants | `new Atelier()` | message contenant tous les champs (nom, responsable...), DAO non appelé | Réussi |
| PL-29 | `creerAtelier` | Heure invalide | début `8h` | message d'erreur contenant `8h`, DAO non appelé | Réussi |
| PL-30 | `creerAtelier` | Fin avant le début | début `14:00`, fin `09:00` | message d'ordre des horaires, DAO non appelé | Réussi |
| PL-31 | `creerAtelier` | Deux heures invalides | début `xx`, fin `yy` | message de 2 lignes (une erreur par ligne) | Réussi |
| PL-32 | `mettreAJourAtelier` | Mise à jour valide | nom `"  Précision "` | nom nettoyé, puis délégation | Réussi |
| PL-33 | `mettreAJourAtelier` | Atelier invalide | créneau `null` | `IllegalArgumentException`, DAO non appelé | Réussi |
| PL-34 | `validerAtelier` | Atelier valide | atelier complet | pas d'exception | Réussi |
| PL-35 | `listerJournees`, `listerAteliers`, `listerEpreuvesNonAffectees`, `listerEpreuvesDisponibles`, `compterEpreuvesActives`, `compterAteliers` | Délégations | valeurs simulées dans le DAO | mêmes valeurs renvoyées | Réussi |
| PL-36 | `supprimerJournee`, `supprimerAtelier` | Délégations | journée 8, atelier 9 | DAO appelé avec 8 et 9 | Réussi |

### Classe `SuiviParticipantServiceTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| SP-01 | `listerPilotes` | Tri nom puis prénom | « martin Paul », « Dupont Zoé », « DUPONT alice » | DUPONT alice, Dupont Zoé, martin Paul (casse ignorée) | Réussi |
| SP-02 | `listerPilotes` | Nom null | un pilote sans nom, un pilote « Abel » | le pilote sans nom en premier, sans exception | Réussi |
| SP-03 | `listerPilotes` | Liste du DAO intacte | 2 pilotes non triés | la liste d'origine n'est pas modifiée | Réussi |
| SP-04 | `listerPilotes` | Aucun pilote | liste vide | liste vide | Réussi |
| SP-05 | `detailler` | Inscrit sans résultat | épreuve active, pilote inscrit, aucun résultat | statut « pas encore saisi », points `null`, valeurs vides, 1 épreuve attendue | Réussi |
| SP-06 | `detailler` | Résultat saisi | résultat de 42,5 points | statut « saisi », points 42,5 | Réussi |
| SP-07 | `detailler` | Pilote disqualifié | résultat disqualifié | statut « disqualifié » | Réussi |
| SP-08 | `detailler` | Épreuve inactive sans résultat | épreuve inactive | ignorée (0 ligne, 0 attendue) | Réussi |
| SP-09 | `detailler` | Épreuve inactive avec résultat | épreuve inactive, résultat de 15 | conservée, statut « saisi » | Réussi |
| SP-10 | `detailler` | Non inscrit sans résultat | épreuve active sans inscription | ignorée (0 ligne, 0 attendue) | Réussi |
| SP-11 | `detailler` | Non inscrit avec résultat | résultat de 20 sans inscription | conservée, statut « saisi » | Réussi |
| SP-12 | `detailler` | Résultats d'un autre pilote | résultat du pilote 2 uniquement | statut « pas encore saisi » pour le pilote 1 | Réussi |
| SP-13 | `detailler` | Ordre et « compte dans le général » | 3 épreuves, la 2e hors général | lignes dans l'ordre des épreuves, indicateurs vrai/faux/vrai, 3 attendues | Réussi |
| SP-14 | `detailler` | Épreuves attendues | A inscrit avec résultat, B inscrit sans résultat, C non inscrit, D inactive | 2 lignes, 2 épreuves attendues | Réussi |
| SP-15 | `detailler` | Total et rang | classement : p2 = 80 (rang 1), p1 = 55,5 (rang 2), p3 = 10 | pour p1 : total 55,5 et rang 2 | Réussi |
| SP-16 | `detailler` | Pilote absent du classement | pilote non classé | total 0, rang 0 | Réussi |
| SP-17 | `detailler` | Valeur entière avec unité | paramètre « Temps » (s), valeur 12 | `Temps : 12 s` | Réussi |
| SP-18 | `detailler` | Valeur décimale | valeur 3,5 | `Temps : 3.5 s` | Réussi |
| SP-19 | `detailler` | Plusieurs paramètres | « Temps de marche » (min) = 45, « Balises » = 8 | `Temps de marche : 45 min ; Balises : 8` | Réussi |
| SP-20 | `detailler` | Libellé avec parenthèse | libellé « Temps (s) », unité `s` | `Temps (s) : 12` (unité non répétée) | Réussi |
| SP-21 | `detailler` | Unité blanche | unité `"  "` | `Balises : 8` | Réussi |
| SP-22 | `detailler` | Paramètre inconnu | variable `mystere` non déclarée | `mystere : 7` | Réussi |
| SP-23 | `detailler` | Résultat sans valeur | aucune valeur saisie | chaîne vide | Réussi |
| SP-24 | `detailler` | Erreur SQL | `EpreuveDAO` qui lève une `SQLException` | `SQLException` propagée | Réussi |

### Classe `ExportPdfServiceTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| EX-01 | `nomFichierParDefaut` | Nom et date | journée « Finale », 15/06/2026 | `Planning - Finale - 15-06-2026.pdf` | Réussi |
| EX-02 | `nomFichierParDefaut` | Sans date | journée « Finale » sans date | `Planning - Finale.pdf` | Réussi |
| EX-03 | `nomFichierParDefaut` | Nom null | nom `null` | `Planning - journée.pdf` | Réussi |
| EX-04 | `nomFichierParDefaut` | Espaces autour du nom | `"  Finale  "` | `Planning - Finale.pdf` | Réussi |
| EX-05 | `nomFichierParDefaut` | Caractères interdits | `Jour 1/2: test?` | `Planning - Jour 1-2- test-.pdf` | Réussi |
| EX-06 | `genererJournee` | Journée standard | 2 ateliers (matin avec 3 épreuves, autre créneau avec 2) | PDF valide d'au moins une page | Réussi |
| EX-07 | `genererJournee` | Aucun atelier | liste vide | PDF valide d'une seule page | Réussi |
| EX-08 | `genererJournee` | Date absente | journée sans date | pas d'exception, PDF valide | Réussi |
| EX-09 | `genererJournee` | Atelier vide | aucune épreuve, lieu et responsable vides | PDF valide | Réussi |
| EX-10 | `genererJournee` | Lieu et responsable null | `null` et `null` | pas d'exception, PDF valide | Réussi |
| EX-11 | `genererJournee` | Textes très longs | nom, lieu, responsable et journée de plus de 300 caractères | PDF valide (textes découpés ou tronqués) | Réussi |
| EX-12 | `genererJournee` | Beaucoup d'ateliers | 25 ateliers de 4 épreuves | PDF de plusieurs pages | Réussi |
| EX-13 | `genererJournee` | Atelier géant | 1 atelier de 120 épreuves | PDF d'au moins 3 pages, la carte continue sur les pages suivantes | Réussi |
| EX-14 | `genererJournee` | Pages selon le contenu | 2 épreuves, puis 80 épreuves | plus de pages avec 80 épreuves | Réussi |
| EX-15 | `genererJournee` | Deux exports de suite | même journée exportée 2 fois | 2 PDF valides (cache du logo statique) | Réussi |
| EX-16 | `exporterJournee` | Écriture du fichier | fichier `planning.pdf` dans un dossier temporaire | fichier créé, contenant un PDF valide | Réussi |
| EX-17 | `exporterJournee` | Dossier inexistant | fichier dans un sous-dossier absent | `IOException` | Réussi |
| EX-18 | `exporterJournee` | Fichier existant | fichier contenant « ancien contenu » | fichier écrasé par un PDF valide | Réussi |

### Classe `EpreuveDAOTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| DE-01 | `creer`, `trouverParId` | Enregistrer puis relire | « Précision », BAREME, clé `temps`, ASC, 1 paramètre obligatoire, barème 100/80 | id attribué (> 0) ; tous les champs, le paramètre et les 2 paliers relus identiques | Réussi |
| DE-02 | `mettreAJour` | Remplacer paramètres et barème | épreuve renommée « Vitesse 2 », nouveau barème de 2 paliers, plus de paramètre | nom modifié, 2 paliers, 0 paramètre | Réussi |
| DE-03 | `listerToutes` | Tri par ordre | « B » (ordre 2) créée avant « A » (ordre 1) | A puis B | Réussi |
| DE-04 | `supprimer` | Suppression | épreuve existante | `trouverParId` renvoie vide | Réussi |
| DE-05 | `creer` | Création invalide | nom `null` (refusé par le schéma) | `SQLException`, base restée vide, auto-commit rétabli | Réussi |
| DE-06 | `trouverParId` | Id inconnu | id 9999 | vide | Réussi |
| DE-07 | `listerToutes` | Chargement complet | épreuve avec 2 paliers et 1 paramètre | paramètres et barème chargés | Réussi |
| DE-08 | `trouverParId` | Barème dans l'ordre des rangs | paliers saisis dans l'ordre 3, 1, 2 | relus dans l'ordre 1, 2, 3 | Réussi |
| DE-09 | `mettreAJour` | Indicateurs booléens | afficher classement vrai, compte dans le général faux, actif faux | valeurs conservées à la relecture | Réussi |

### Classe `InscriptionDAOTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| DI-01 | `inscrire` | Pas de doublon | même pilote inscrit 2 fois à la même épreuve | 1 seule inscription | Réussi |
| DI-02 | `desinscrire` | Retirer une inscription | pilote inscrit puis désinscrit | plus aucun inscrit | Réussi |
| DI-03 | `inscrireTousLesPilotes` | Inscrire tout le monde sans doubler | 2 pilotes dont 1 déjà inscrit | 2 inscrits | Réussi |
| DI-04 | `inscrirePiloteAToutesLesEpreuvesActives` | Épreuves actives seulement | 1 épreuve active, 1 inactive | inscrit uniquement à l'épreuve active | Réussi |
| DI-05 | `PiloteDAO.supprimer` | Suppression d'un pilote inscrit | pilote inscrit à une épreuve | soit ses inscriptions disparaissent (cascade), soit la suppression est refusée et l'inscription reste | Réussi |
| DI-06 | `listerEpreuvesDuPilote` | Épreuves d'un pilote | pilote inscrit à E1 et E2 | les 2 épreuves | Réussi |
| DI-07 | `inscrireTousLesPilotes` | Aucun pilote | épreuve sans pilote en base | aucun inscrit | Réussi |
| DI-08 | `inscrirePiloteAToutesLesEpreuvesActives` | Appel répété | même appel 2 fois | pas de doublon | Réussi |

### Classe `PiloteDAOTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| DP-01 | `creer`, `trouverParId` | Enregistrer puis relire | licence `LIC-001`, Dupont, Jean, département 31, 80,5 kg, né en 1990, numéro 7, catégorie OPEN | id attribué ; tous les champs relus identiques, date d'inscription renseignée | Réussi |
| DP-02 | `trouverParId` | Champs optionnels absents | pilote sans poids, année ni numéro | relus `null` | Réussi |
| DP-03 | `trouverParId` | Id inconnu | id 9999 | vide | Réussi |
| DP-04 | `creer` | Licence en double | 2 pilotes avec la licence `LIC-001` | `SQLException` | Réussi |
| DP-05 | `mettreAJour` | Numéro de pilote en double | 2 pilotes avec le numéro 7 | `SQLException` | Réussi |
| DP-06 | `mettreAJour` | Modification des champs | nom « Durand », 75 kg, catégorie OPEN | valeurs relues modifiées | Réussi |
| DP-07 | `supprimer` | Suppression | pilote existant | `trouverParId` renvoie vide | Réussi |
| DP-08 | `listerTous` | Tri nom puis prénom | Martin, Dupont, Bernard | Bernard, Dupont, Martin | Réussi |
| DP-09 | `mettreAJour` | Catégorie conservée | catégorie passée à OPEN | OPEN à la relecture | Réussi |
| DP-10 | `creer` | Pilotes sans numéro | 2 pilotes sans numéro de pilote | acceptés (2 pilotes en base) | Réussi |

### Classe `PlanningDAOTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| DL-01 | `creerJournee`, `listerJournees` | Id, ordre et date | journées « J1 » et « J2 », date 15/06/2026 | id attribué, ordre croissant, date relue | Réussi |
| DL-02 | `creerAtelier` | Ordre des épreuves | épreuves ajoutées dans l'ordre E3, E1, E2 | relues dans le même ordre | Réussi |
| DL-03 | `creerAtelier` | Une épreuve, un seul atelier | même épreuve ajoutée à un 2e atelier | le 1er atelier perd l'épreuve, 1 seule affectation au total | Réussi |
| DL-04 | `listerEpreuvesNonAffectees`, `listerEpreuvesDisponibles` | Épreuves à placer | 1 épreuve placée, 1 libre | non affectées : « Libre » ; disponibles pour l'atelier : 2 (libre + déjà dans l'atelier) | Réussi |
| DL-05 | `mettreAJourAtelier` | Champs vides | lieu `"   "`, responsable `""` | enregistrés comme `null` | Réussi |
| DL-06 | `supprimerJournee` | Suppression en cascade | journée avec un atelier et une épreuve | journée et atelier supprimés, épreuve conservée et de nouveau « à placer » | Réussi |
| DL-07 | `compterAteliers` | Comptage par journée | J1 avec 2 ateliers, J2 sans atelier | 2 et 0 | Réussi |
| DL-08 | `compterEpreuvesActives` | Épreuves inactives ignorées | 1 active, 1 inactive | 1 | Réussi |
| DL-09 | `supprimerAtelier` | Libérer les épreuves | atelier contenant une épreuve | atelier supprimé, épreuve de nouveau non affectée | Réussi |
| DL-10 | `mettreAJourAtelier` | Remplacer les épreuves | atelier avec E1 remplacée par E2 | l'atelier contient E2, E1 redevient non affectée | Réussi |
| DL-11 | `mettreAJourJournee` | Nom et date | nom « Finale », date 02/01/2027 | valeurs relues modifiées | Réussi |
| DL-12 | `creerJournee` | Journée sans date | date non renseignée | relue `null` | Réussi |

### Classe `ResultatDAOTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| DR-01 | `enregistrer`, `trouver` | Enregistrer puis relire | valeur `distance` = 12,5, 42 points, saisi par `benevole1` | valeurs JSON relues, points, non disqualifié, bénévole et date de saisie renseignés | Réussi |
| DR-02 | `enregistrer` | Mise à jour sans doublon | résultat enregistré à 10 points, puis à 55 points et disqualifié | 1 seul résultat, 55 points, disqualifié | Réussi |
| DR-03 | `enregistrer` | Pilote inexistant | pilote d'id 9999 | `SQLException` | Réussi |
| DR-04 | `listerParEpreuve`, `listerTous` | Listes | 1 pilote, 2 épreuves avec un résultat chacune | 1 résultat pour E1, 2 au total | Réussi |
| DR-05 | `supprimer` | Suppression | résultat existant | `trouver` renvoie vide | Réussi |
| DR-06 | `trouver` | Résultat inconnu | aucun résultat saisi | vide | Réussi |
| DR-07 | `enregistrer` | Plusieurs valeurs | `distance`, `temps` = 3,25, `balises` = 4 | 3 valeurs relues | Réussi |
| DR-08 | `enregistrer` | Deux pilotes sur une épreuve | pilotes à 10 et 20 points | 2 résultats distincts, points corrects pour chacun | Réussi |

### Classe `UtilisateurDAOTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| DU-01 | `creer`, `trouverParIdentifiant` | Créer puis retrouver | compte `alice` actif | id attribué, mot de passe haché et rôle relus, pas de pilote lié | Réussi |
| DU-02 | `trouverParIdentifiant` | Compte inactif | compte `bob` inactif | vide (pas de connexion possible) | Réussi |
| DU-03 | `definirActif` | Réactiver un compte | `bob` inactif, puis activé | retrouvé | Réussi |
| DU-04 | `mettreAJourMotDePasse` | Changer le mot de passe | nouveau hachage `hash-2` | `hash-2` relu | Réussi |
| DU-05 | `creer` | Identifiant en double | 2 comptes `alice` | `SQLException` | Réussi |
| DU-06 | `supprimer` | Suppression | compte `alice` | introuvable et absent de la liste | Réussi |
| DU-07 | `listerTous` | Tri par identifiant | `zoe`, `alice`, `marc` (inactif) | alice, marc, zoe ; le compte inactif est bien listé | Réussi |
| DU-08 | `definirActif` | Désactiver un compte | `alice` actif, puis désactivé | introuvable à la connexion | Réussi |
| DU-09 | `creer` | Compte lié à un pilote | utilisateur `jean` lié au pilote Dupont | identifiant du pilote conservé | Réussi |
| DU-10 | `trouverParIdentifiant` | Identifiant inconnu | `personne` | vide | Réussi |

### Classe `HistoriqueDAOTest`
 
| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| DH-01 | `journaliser` | Première saisie | pas d'état avant, résultat à 120 points | une ligne SAISIE, points avant vides, nom « Jean Dupont », licence, épreuve, catégorie `Pompier-H`, uuid et date renseignés | Réussi |
| DH-02 | `journaliser` | Aucun changement | mêmes points et même statut avant et après | aucune ligne enregistrée | Réussi |
| DH-03 | `journaliser` | Points différents | 10 puis 15 points | une ligne MODIFICATION, avant 10, après 15, écart 5 | Réussi |
| DH-04 | `journaliser` | Disqualification | 80 points puis 0 point disqualifié | type DISQUALIFICATION | Réussi |
| DH-05 | `journaliser` | Disqualification sans changement de points | 0 point avant et après, statut passé à disqualifié | ligne enregistrée, type DISQUALIFICATION | Réussi |
| DH-06 | `journaliser` | Première saisie disqualifiée | pas d'état avant, résultat disqualifié | type DISQUALIFICATION et non SAISIE | Réussi |
| DH-07 | `journaliser` | Déjà disqualifié, points modifiés | disqualifié à 0 puis à 5 points | type MODIFICATION | Réussi |
| DH-08 | `journaliser` | Type imposé par l'appelant | type RECALCUL_BAREME sur un résultat disqualifié | type RECALCUL_BAREME conservé | Réussi |
| DH-09 | `journaliser` | Motif | motif entouré d'espaces, motif blanc, motif de 800 caractères | motif nettoyé, `null`, tronqué à 500 caractères | Réussi |
| DH-10 | `journaliser` | Valeurs saisies | valeur `temps` = 812 | JSON relu avec `temps` = 812 | Réussi |
| DH-11 | `journaliser` | Auteur sans session | aucun utilisateur connecté | auteur = champ « saisi par » du résultat, rôle vide | Réussi |
| DH-12 | `journaliser` | Auteur connecté | utilisateur `benevole1` (BENEVOLE) connecté | auteur `benevole1`, rôle `BENEVOLE` | Réussi |
| DH-13 | `journaliser` | Pilote et épreuve introuvables | identifiants 9999 | ligne créée, noms et catégorie à `null` | Réussi |
| DH-14 | `journaliser` | Historique après suppression du pilote | pilote supprimé après la journalisation | le nom « Jean Dupont » est toujours dans l'historique | Réussi |
| DH-15 | `journaliserSuppression` | Suppression d'un résultat | résultat à 75 points | type SUPPRESSION, avant 75, après 0, pas de valeurs JSON | À Réussi |
| DH-16 | `listerTous` | Historique vide | aucune action | liste vide | Réussi |
| DH-17 | `listerTous` | Ordre | 3 saisies à 1, 2 et 3 points | lignes de la plus récente à la plus ancienne (3, 2, 1) | Réussi |
| DH-18 | `construireCategorie` | Catégorie et genre | `POMPIER`/`Homme`, `OPEN`/`femme`, `OPEN`/` h ` | `Pompier-H`, `Open-F`, `Open-H` | Réussi |
| DH-19 | `construireCategorie` | Sans genre ou code inconnu | (`null`, `null`), (`OPEN`, blanc), (`inconnu`, vide) | `Pompier`, `Open`, `Pompier` | Réussi |

### Classe `DatabaseManagerTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| DM-01 | `getDataDirectory` | Dossier de données | appel sans argument | chemin absolu, se terminant par `data` | Réussi |
| DM-02 | `urlBase` | URL de la base | appel sans argument | commence par `jdbc:h2:file:` + chemin du dossier de données, sans antislash, se termine par `;AUTO_SERVER=TRUE` | Réussi |

### Classe `CategorieConfigTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| CC-01 | `analyser` | Règle vide | `null`, `""`, `"   "` | aucune plage | Réussi |
| CC-02 | `analyser` | Numéro seul | `46` | 1 plage [46, 46] | Réussi |
| CC-03 | `analyser` | Plage | `100-199` | 1 plage [100, 199] | Réussi |
| CC-04 | `analyser` | Numéro et plage | `46, 100-199` | 2 plages [46, 46] et [100, 199] | Réussi |
| CC-05 | `analyser` | Point-virgule | `5; 10-12, 20` | 3 plages | Réussi |
| CC-06 | `analyser` | Plage inversée | `199-100` | [100, 199] | Réussi |
| CC-07 | `analyser` | Espaces tolérés | `"  7 - 9 ,  12  "` | [7, 9] et [12, 12] | Réussi |
| CC-08 | `analyser` | Séparateurs en trop | `",,46,, ,"` | 1 plage [46, 46] | Réussi |
| CC-09 | `analyser` | Morceaux invalides | `abc, 12, 5-x, -, 3.5, 99999999999` | seule la plage [12, 12] est conservée | Réussi |
| CC-10 | `analyser` | Doublons | `5, 5` | 2 plages (non fusionnées) | Réussi |
| CC-11 | `deduire` | Numéro null | règle `1-1000`, numéro `null` | POMPIER | Réussi |
| CC-12 | `deduire` | Aucune règle | règle vide, numéros 46 et 150 | POMPIER pour les deux | Réussi |
| CC-13 | `deduire` | Numéro isolé | règle `46`, numéros 45, 46, 47 | OPEN seulement pour 46 | Réussi |
| CC-14 | `deduire` | Bornes comprises | règle `100-199`, numéros 99, 100, 150, 199, 200 | POMPIER, OPEN, OPEN, OPEN, POMPIER | Réussi |
| CC-15 | `deduire` | Plusieurs règles | règle `46, 100-199`, numéros 46, 120, 47, 1 | OPEN, OPEN, POMPIER, POMPIER | Réussi |
| CC-16 | `deduire` | Plage inversée | règle `199-100`, numéro 150 | OPEN | Réussi |
| CC-17 | `deduire` | Règle invalide | règle `n'importe quoi`, numéro 46 | POMPIER | Réussi |
| CC-18 | `definirRegle` | Remplacement de la règle | règle `46` puis `50` | 46 devient POMPIER, 50 devient OPEN | Réussi |
| CC-19 | `descriptionNumerosOpen` | Numéros et plages | règle `46, 100-199` | `46, 100-199` | Réussi |
| CC-20 | `descriptionNumerosOpen` | Plage d'un seul numéro | règle `46-46` | `46` | Réussi |
| CC-21 | `descriptionNumerosOpen` | Normalisation | règle `199-100; 5` | `100-199, 5` | Réussi |
| CC-22 | `descriptionNumerosOpen` | Aucune règle | règle vide | chaîne vide | Réussi |

### Classe `MessageErreurUtilTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| ME-01 | `traduire` | Erreur null | `null` | « Une erreur inconnue est survenue. » | Réussi |
| ME-02 | `traduire` | Exception inconnue | `RuntimeException` avec un message technique | message technique générique, sans fuite du message brut | Réussi |
| ME-03 | `traduire` | Exception sans message | `RuntimeException` sans message | message technique générique | Réussi |
| ME-04 | `traduire` | Timeout HTTP | `HttpTimeoutException` | message commençant par « Supabase ne répond pas » | Réussi |
| ME-05 | `traduire` | Timeout socket | `SocketTimeoutException` | message commençant par « Supabase ne répond pas » | Réussi |
| ME-06 | `traduire` | Timeout dans la cause | `RuntimeException` enveloppant un `SocketTimeoutException` | « Supabase ne répond pas » | Réussi |
| ME-07 | `traduire` | Connexion impossible | `ConnectException`, `UnknownHostException`, `NoRouteToHostException`, `UnresolvedAddressException` | « Impossible de joindre Supabase » pour chacune | Réussi |
| ME-08 | `traduire` | Connexion impossible dans la cause | `IOException` enveloppant un `UnknownHostException` | « Impossible de joindre Supabase » | Réussi |
| ME-09 | `traduire` | URL Supabase invalide | 3 `IllegalArgumentException` (caractère interdit, schéma attendu, URL non absolue) | « L'adresse (URL) Supabase n'est pas valide » | Réussi |
| ME-10 | `traduire` | Message Supabase en français | « Supabase a refusé la requête (HTTP 401)... » | message renvoyé tel quel | Réussi |
| ME-11 | `traduire` | Message de synchronisation | « La synchronisation a échoué : 3 pilotes non envoyés. » | message renvoyé tel quel | Réussi |
| ME-12 | `traduire` | Priorité Supabase sur doublon | message Supabase contenant « duplicate key » | renvoyé tel quel, pas pris pour un doublon local | Réussi |
| ME-13 | `traduire` | Doublon de numéro de pilote | `SQLException` H2 sur `NUMERO_PILOTE` | « Ce numéro de pilote est déjà attribué à un autre pilote. » | Réussi |
| ME-14 | `traduire` | Doublon de licence | `SQLException` H2 sur `NUMERO_LICENCE` | « Ce numéro de licence est déjà utilisé par un autre pilote. » | Réussi |
| ME-15 | `traduire` | Doublon sur la table pilotes | « Duplicate entry in table PILOTES » (sans colonne) | message sur la licence | Réussi |
| ME-16 | `traduire` | Doublon d'identifiant | doublon sur `IDENTIFIANT`, puis sur la table `UTILISATEURS` | « Cet identifiant de compte est déjà utilisé. Choisissez-en un autre. » | Réussi |
| ME-17 | `traduire` | Autre doublon | doublon sur `EPREUVES(NOM)` | message générique de doublon | Réussi |
| ME-18 | `traduire` | Doublon hors SQL | `RuntimeException("Duplicate key")` | message générique de doublon | Réussi |
| ME-19 | `traduire` | Clé étrangère | « Referential integrity constraint violation... », « violates foreign key constraint » | « Impossible de supprimer cet élément : il est encore utilisé ailleurs (résultats, inscriptions...). » | Réussi |
| ME-20 | `traduire` | Champ obligatoire | « NULL not allowed for column "NOM" », « violates not-null constraint » | « Un champ obligatoire n'a pas été renseigné. Merci de vérifier votre saisie. » | Réussi |
| ME-21 | `traduire` | Erreur de conversion | 2 `SQLException` de conversion, `NumberFormatException("abc")` | « Une valeur saisie n'est pas au bon format (un nombre est attendu). » | Réussi |
| ME-22 | `traduire` | `NumberFormatException` sans message | `new NumberFormatException()` | « Une valeur numérique attendue n'est pas valide. » | Réussi |
| ME-23 | `traduire` | Autre `SQLException` | « Database may be already in use » | message « Impossible d'accéder à la base de données locale », sans fuite du texte brut | Réussi |
| ME-24 | `traduire` | Variable de formule inconnue | 3 formulations (« is undefined », « not found », « Unknown variable ») | « La formule utilise un nom de variable inconnu » | Réussi |
| ME-25 | `traduire` | Priorité variable inconnue | `IllegalArgumentException("Variable 'temps' not found")` | message dédié à la formule, pas le message brut | Réussi |
| ME-26 | `traduire` | `IllegalArgumentException` en français | « Le nom de l'épreuve est obligatoire » | message renvoyé tel quel | Réussi |
| ME-27 | `traduire` | `IllegalStateException` en français | « L'épreuve à dupliquer n'existe plus. » | message renvoyé tel quel | Réussi |
| ME-28 | `traduire` | Exception sans message utile | `IllegalArgumentException()`, `IllegalStateException("   ")` | « La demande n'a pas pu être traitée. » | Réussi |
| ME-29 | `traduire` | Message multi-lignes | message d'atelier invalide avec puces | message conservé tel quel (sauts de ligne compris) | Réussi |

### Classe `PdfSimpleTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| PD-01 | `Couleur.hex` | Formats valides | `#1b3a5c`, `1B3A5C`, `#ffffff`, `#000000` | (27, 58, 92), (27, 58, 92), (255, 255, 255), (0, 0, 0) | Réussi |
| PD-02 | `Couleur.hex` | Valeur invalide | `#zzzzzz`, `#fff` (forme courte) | `NumberFormatException` puis `RuntimeException` (pas de couleur fausse en silence) | Réussi |
| PD-03 | `largeur` | Texte vide | `null`, `""` | 0 | Réussi |
| PD-04 | `largeur` | Valeurs Helvetica connues | `A` à 10 pt, `AA` à 20 pt, `0123456789` à 10 pt, espace à 12 pt | 6,67 ; 26,68 ; 55,6 ; 3,336 | Réussi |
| PD-05 | `largeur` | Police grasse | `A` en gras à 10 pt ; `Parapente` en gras et en normal | 7,22 ; le gras est plus large que le normal | Réussi |
| PD-06 | `largeur` | Proportionnalité et additivité | `Championnat 2026` à 10 et 20 pt ; `A` + `B` contre `AB` | largeur doublée à 20 pt ; largeur de `AB` = somme (pas de crénage) | Réussi |
| PD-07 | `largeur` | Lettres accentuées | `é` contre `e`, `à` contre `a`, dans les deux polices | même largeur que la lettre de base | Réussi |
| PD-08 | `largeur` | Caractère hors Windows-1252 | `日` contre `?` | même largeur que `?`, sans exception | Réussi |
| PD-09 | `decouper` | Texte vide | `null`, `""`, `"   \n\t "` | aucune ligne | Réussi |
| PD-10 | `decouper` | Texte qui tient | `Terrain A`, largeur max 500 | une seule ligne `Terrain A` | Réussi |
| PD-11 | `decouper` | Normalisation des espaces | `"  a   b\n c "` | une ligne `a b c` | Réussi |
| PD-12 | `decouper` | Coupe aux espaces | `aaa bbb ccc`, largeur = celle de `aaa bbb` | `aaa bbb` puis `ccc` | Réussi |
| PD-13 | `decouper` | Largeur respectée, aucun mot perdu | phrase de 10 mots, largeur max 100 | plusieurs lignes toutes ≤ 100 ; lignes recollées = texte d'origine | Réussi |
| PD-14 | `decouper` | Mot plus long que la ligne | `abcdefghij`, largeur = celle de `abcde` | `abcde` puis `fghij` | Réussi |
| PD-15 | `decouper` | Mot trop long après un mot normal | `ab abcdefghij`, largeur = celle de `abcde` | `ab` reste seul sur la 1re ligne ; le reste est coupé en morceaux qui tiennent | Réussi |
| PD-16 | `decouper` | Largeur plus petite qu'un caractère | `abc`, largeur max 1 | `a`, `b`, `c` (une lettre par ligne), sans boucle infinie (délai de 5 s) | Réussi |
| PD-17 | `tronquer` | Texte nul ou court | `null`, `""`, `Court` (largeur 500) | `null`, `""`, `Court` inchangés | Réussi |
| PD-18 | `tronquer` | Texte trop long | `Championnat de France de Parapente sapeur-pompiers`, largeur 100 | préfixe du texte + `…`, plus court que l'original, largeur ≤ 100 | Réussi |
| PD-19 | `tronquer` | Espace avant la coupure | `Bonjour monde`, largeur = celle de `Bonjour …` | `Bonjour…` (pas `Bonjour …`) | Réussi |
| PD-20 | `tronquer` | Largeur minuscule | `Bonjour`, largeur 1 | `B…` (au moins le 1er caractère) | Réussi |
| PD-21 | `nombrePages` | Compte des pages | 3 appels à `nouvellePage` | 0 au départ, puis 3 | Réussi |
| PD-22 | `texte` | Page créée automatiquement | texte dessiné sans page | 1 page | Réussi |
| PD-23 | `allerPage` | Retour sur une page précédente | 2 pages ; retour à la page 0 puis `P1bis` | `P1bis` sur la page 1 uniquement ; la page 2 reste intacte | Réussi |
| PD-24 | `allerPage` | Index inexistant | index 5 avec 1 page | `IndexOutOfBoundsException` | Réussi |
| PD-25 | `texte` | Commandes PDF | `Bonjour`, rouge, 12 pt, x = 10, y = 20 | `1 0 0 rg BT /F1 12 Tf 10 821.89 Td (Bonjour) Tj ET` (axe Y inversé) | Réussi |
| PD-26 | `texte` | Police grasse | `Titre`, gras, 14 pt | ressource `/F2 14 Tf` | Réussi |
| PD-27 | `texte` | Texte vide | `null`, `""` | rien n'est écrit dans la page | Réussi |
| PD-28 | `texte` | Caractères spéciaux | `a(b)c\d` | parenthèses et antislash échappés : `(a\(b\)c\\d) Tj` | Réussi |
| PD-29 | `texte` | Retours à la ligne | `a\nb\rc` | remplacés par des espaces : `(a b c) Tj` | Réussi |
| PD-30 | `texte` | Accents et euro | `Été 5€` | encodé en Windows-1252 : `É` = 0xC9, `é` = 0xE9, `€` = 0x80 | Réussi |
| PD-31 | `texteDroite` | Alignement à droite | `A`, xDroite = 100, y = 50, 10 pt | x = 100 − 6,67 = 93,33 ; y = 791,89 | Réussi |
| PD-32 | `texteCentre` | Centrage | `AA`, xCentre = 100, y = 50, 10 pt | x = 100 − 13,34 / 2 = 93,33 | Réussi |
| PD-33 | `rectangle` | Fond seul | fond rouge, sans bordure | `q 1 0 0 rg 10 771.89 100 50 re f Q` | Réussi |
| PD-34 | `rectangle` | Bordure seule | bordure bleue, épaisseur 2 | `q 0 0 1 RG 2 w 10 771.89 100 50 re S Q` | Réussi |
| PD-35 | `rectangle` | Fond et bordure | fond rouge, bordure bleue | commande de remplissage et de trait `re B` | Réussi |
| PD-36 | `rectangle`, `rectangleArrondi` | Ni fond ni bordure | fond et bordure `null` | rien n'est écrit | Réussi |
| PD-37 | `rectangleArrondi` | Coins arrondis | rayon 8, fond rouge | 4 courbes de Bézier, chemin fermé (`h f Q`), pas de `re` | Réussi |
| PD-38 | `rectangleArrondi` | Rayon trop grand | rectangle 20 × 10, rayon 999 | rayon limité, pas d'exception, courbes présentes | Réussi |
| PD-39 | `ligne` | Segment | de (0, 0) à (100, 0), noir, épaisseur 1 | `q 0 0 0 RG 1 w 0 841.89 m 100 841.89 l S Q` | Réussi |
| PD-40 | `aUneImage` | Présence d'une image | avant puis après `definirImage` | faux puis vrai | Réussi |
| PD-41 | `image` | Sans image définie | appel de `image` sans `definirImage` | rien n'est dessiné | Réussi |
| PD-42 | `image` | Avec image définie | image 50 × 40 en (10, 20) | `q 50 0 0 40 10 781.89 cm /Im1 Do Q` | Réussi |
| PD-43 | `ecrire` | PDF sans page | aucune page créée | une page vide, en-tête `%PDF-1.4`, fin `%%EOF`, `/Count 1`, table xref cohérente | Réussi |
| PD-44 | `ecrire` | En-tête binaire | document vide | commentaire binaire (octets 0xE2 0xE3 0xCF 0xD3) après `%` | Réussi |
| PD-45 | `ecrire` | Structure de base | 1 page | catalogue, polices Helvetica et Helvetica-Bold (WinAnsi), format A4 (`595.28 × 841.89`), ni image ni `/XObject` | Réussi |
| PD-46 | `ecrire` | Pages sans image | 3 pages | `/Count 3`, `/Kids [ 6 0 R 8 0 R 10 0 R ]` | Réussi |
| PD-47 | `ecrire` | Pages avec image | image 240 × 200, 2 pages | `/Kids [ 7 0 R 9 0 R ]`, image `/Width 240 /Height 200`, filtre `DCTDecode`, `/Im1 6 0 R` | Réussi |
| PD-48 | `ecrire` | Table xref, une page | 1 page avec texte | `startxref`, `/Size` et chaque entrée pointent sur le bon objet | Réussi |
| PD-49 | `ecrire` | Table xref, plusieurs pages | 4 pages avec texte gras | table xref cohérente | Réussi |
| PD-50 | `ecrire` | Table xref avec image | image binaire (octets 0, 10, 13…), 2 pages | table xref cohérente | Réussi |
| PD-51 | `ecrire` | Longueur des flux | texte + rectangle sur 1 page | `/Length` égale à la taille réelle du flux | Réussi |
| PD-52 | `setTitreDocument` | Titre | `Planning` | `/Title <FEFF0050006C0061006E006E0069006E0067>` (UTF-16 hexadécimal) | Réussi |
| PD-53 | `setTitreDocument` | Titre accentué | `Été` | `/Title <FEFF00C9007400E9>` | Réussi |
| PD-54 | `setTitreDocument` | Titre nul | `null` | `/Title <FEFF>` (titre vide), sans exception | Réussi |
| PD-55 | `ecrire` | Producteur et date | 1 page | `/Producer <FEFF…` et `/CreationDate (D:aaaaMMjjHHmmss)` | Réussi |
| PD-56 | `ecrire` | Écriture répétée | même document écrit 2 fois | même taille et même contenu de pages | Réussi |

### Classe `SecuriteUtilTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| SU-01 | `hacher` | Vecteurs SHA-256 connus | `""`, `abc`, `hello`, `password` | hachés publics de référence (`e3b0c442…`, `ba7816bf…`, `2cf24dba…`, `5e884898…`) | Réussi |
| SU-02 | `hacher` | Format du haché | `MotDePasse!2026` | 64 caractères hexadécimaux en minuscules | Réussi |
| SU-03 | `hacher` | Zéros initiaux conservés | 2000 entrées `mot-de-passe-0` à `-1999` | toujours 64 caractères hexadécimaux | Réussi |
| SU-04 | `hacher` | Déterminisme | `secret123` haché 2 fois | même haché | Réussi |
| SU-05 | `hacher` | Entrées différentes | `secret`, `Secret`, `secret ` (espace final), ` secret` (espace initial), `secret1` | 5 hachés distincts (sensible à la casse et aux espaces) | Réussi |
| SU-06 | `hacher` | Pas de mot de passe en clair | `secret123` | le haché ne contient pas `secret123` | Réussi |
| SU-07 | `hacher` | Encodage UTF-8 | `Élodie`, `mot de passe é à ç`, `pässwörd`, `密码`, `€uro ` | identique à `MessageDigest` SHA-256 en UTF-8 | Réussi |
| SU-08 | `hacher` | Mot de passe très long | 100 000 caractères `a` | haché de 64 caractères, pas de limite de taille | Réussi |
| SU-09 | `hacher` | Entrée nulle | `null` | `NullPointerException` (comportement actuel) | Réussi |

### Classe `SessionManagerTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| SE-01 | `getUtilisateurConnecte` | État initial | aucune connexion | `null` | Réussi |
| SE-02 | `connecter` | Mémorisation de l'utilisateur | un utilisateur simulé | `getUtilisateurConnecte` retourne le même objet | Réussi |
| SE-03 | `deconnecter` | Vider la session | connexion puis déconnexion | `null` | Réussi |
| SE-04 | `deconnecter` | Sans être connecté | déconnexion sans connexion préalable | aucune exception, toujours `null` | Réussi |
| SE-05 | `connecter` | Nouvelle connexion | deux utilisateurs connectés l'un après l'autre | le second remplace le premier | Réussi |
| SE-06 | `connecter` | Connexion avec `null` | `connecter(null)` après une connexion | équivaut à une déconnexion : `null` | Réussi |
| SE-07 | `connecter`, `deconnecter` | Cycle complet | connexion, déconnexion, reconnexion | connecté, puis `null`, puis connecté avec le même utilisateur | Réussi |

### Classe `HistoriquePointTest`
 
| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| HP-01 | `getEcart` | Écart de points | 10 puis 4, et 4 puis 10 | -6 et 6 | Réussi |
| HP-02 | `getEcart` | Première saisie | points avant vides, 120 après | 120 | Réussi |
| HP-03 | `getEcart` | Tout à `null` | points avant et après vides | 0 | Réussi |
| HP-04 | `formaterPoints` | Formatage | 700, 0, -3, 12,5, 12,25, 10,05 | `700`, `0`, `-3`, `12,5`, `12,25`, `10,05` | Réussi |
| HP-05 | `formaterPoints` | Valeur proche d'un entier | 100,001 | `100` attendu ; aujourd'hui `100,` (virgule orpheline) | Réussi |
| HP-06 | `getMessage` | Gain de points | Bénévole `User40`, 100 à 800 points, `Pompier-H`, épreuve « Marche & Vol » | « Bénévole [User40] : Participant [Jean Dupont] gagne 700 pts en catégorie Pompier-H sur « Marche & Vol » » | Réussi |
| HP-07 | `getMessage` | Perte avec motif | Comité des pilotes `User11`, 600 à 50 points, motif entouré d'espaces | phrase avec « perd 550 pts » et « pour « Descente dangereuse » », motif sans espaces | Réussi |
| HP-08 | `getMessage` | Points inchangés | 12,5 avant et après | « … reste à 12,5 pts » | Réussi |
| HP-09 | `getMessage` | Disqualification | 100 à 0 point, type DISQUALIFICATION | phrase terminée par « (disqualification) » | Réussi |
| HP-10 | `getMessage` | Recalcul du barème | 100 à 90 points, type RECALCUL_BAREME | phrase terminée par « (recalcul du barème) » | Réussi |
| HP-11 | `getMessage` | Suppression | 50 à 0 point, puis 0 à 0 point, type SUPPRESSION | « … voit son résultat supprimé et perd 50 pts », puis « … voit son résultat supprimé » | Réussi |
| HP-12 | `getMessage` | Valeurs de repli | auteur, rôle et pilote absents | « Utilisateur [inconnu] : Participant [?] gagne 10 pts » | Réussi |
| HP-13 | `getMessage` | Rôle inconnu | rôle `ROLE_DISPARU`, catégorie blanche, épreuve vide | rôle affiché tel quel, catégorie et épreuve ignorées | Réussi |
 
### Classe `EnumsModelTest`
 
| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| EM-01 | `Categorie.depuisCode` | OPEN reconnu | `OPEN`, ` open ` | `OPEN` | Réussi |
| EM-02 | `Categorie.depuisCode` | Valeur par défaut | `null`, vide, `POMPIER`, `autre` | `POMPIER` | Réussi |
| EM-03 | `Categorie` | Libellés | `POMPIER`, `OPEN` | `Pompier`, `Open` | Réussi |
| EM-04 | `TypeActionPoints.depuisCode` | Codes connus | chaque nom, et `  suppression ` | type correspondant, casse et espaces ignorés | Réussi |
| EM-05 | `TypeActionPoints.depuisCode` | Valeur par défaut | `null`, `???` | `MODIFICATION` | Réussi |
| EM-06 | `TypeActionPoints` | Libellés | `RECALCUL_BAREME`, `DISQUALIFICATION` | `Recalcul du barème`, `Disqualification` | Réussi |
| EM-07 | `FiltreGenre.GENERAL` | Accepte tout le monde | pilote Homme, sans genre, `null` | accepté dans les 3 cas | Réussi |
| EM-08 | `FiltreGenre.HOMMES`, `FEMMES` | Comparaison du genre | `Homme`, ` homme `, `Femme`, `FEMME` | accepté pour le bon genre, refusé pour l'autre, casse et espaces ignorés | Réussi |
| EM-09 | `FiltreGenre` | Pilote sans genre | genre `null`, pilote `null` | refusé | Réussi |
| EM-10 | `FiltreGenre` | Libellé | `HOMMES`, `GENERAL` | `Hommes`, `Général (hommes + femmes)` | Réussi |
| EM-11 | `FiltreCategorie.TOUTES` | Accepte tout | pilote open, pilote pompier, `null` | accepté dans les 3 cas | Réussi |
| EM-12 | `FiltreCategorie.POMPIER`, `OPEN` | Filtre par catégorie | pilotes pompier et open, `null` | seule la catégorie demandée est acceptée, `null` refusé | Réussi |
| EM-13 | `Role`, `Creneau` | Libellés | `RESPONSABLE_EPREUVE`, `COMITE_PILOTES`, `APRES_MIDI`, `MATIN` | `Responsable de l'épreuve`, `Comité des pilotes`, `Après-midi`, `Matin` | Réussi |
 
### Classe `PiloteTest`
 
| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| PI-01 | constructeur | Valeurs par défaut | nouveau pilote | catégorie POMPIER, numéro de pilote, poids et genre vides | Réussi |
| PI-02 | `setCategorie` | Catégorie `null` | catégorie OPEN puis `null` | retombe sur POMPIER | Réussi |
| PI-03 | `getAge` | Âge | année de naissance 1990, puis aucune | année en cours - 1990, puis 0 | Réussi |
| PI-04 | `getNomComplet` | Nom complet | « Jean » « Dupont », puis prénom absent | « Jean Dupont », puis « Dupont » sans le mot « null » | Réussi |
| PI-05 | `toString` | Affichage avec licence | licence absente, blanche, puis `LIC-001` | « Jean Dupont », « Jean Dupont », « Jean Dupont (n°LIC-001) » | Réussi |
 
### Classe `ResultatTest`
 
| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| RE-01 | constructeur | Valeurs par défaut | nouveau résultat | valeurs vides (jamais `null`), pas d'état « avant », non disqualifié | Réussi |
| RE-02 | `setEtatAvant` | État « avant » vide | `setEtatAvant(null)` | état marqué comme fourni, valeur `null` (le pilote n'avait pas de résultat) | Réussi |
| RE-03 | `setEtatAvant` | État « avant » renseigné | résultat à 42 points | même objet conservé, état marqué comme fourni | Réussi |
 
### Classe `RapportSyncTest`
 
| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| RS-01 | `ajouterAvertissement` | Cumul des avertissements | « premier » puis « second » | « premier » puis « premier\nsecond » | Réussi |
| RS-02 | `ajouterAvertissement` | Avertissement existant vide | avertissement « blanc » puis « réel » | remplacé par « réel » | Réussi |
| RS-03 | `resume` | Compteurs reçus et envoyés | valeurs de 1 à 12 sur chaque type de données | chaque ligne affiche les bons nombres | Réussi |
| RS-04 | `resume` | Sans suppression ni avertissement | rapport vide | ni « Suppressions » ni « ⚠ » | Réussi |
| RS-05 | `resume` | Section « Suppressions » | 2 pilotes, 1 épreuve, 3 inscriptions, 4 résultats, 5 comptes, 6 planning | ligne détaillée avec les 6 compteurs | Réussi |
| RS-06 | `resume` | Planning supprimé seul | 1 journée ou atelier supprimé | section « Suppressions » affichée | Réussi |
| RS-07 | `resume` | Avertissement | un avertissement ajouté | message en fin de résumé, précédé de « ⚠ » | Réussi |
 
### Classe `SyncConfigTest`
 
| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| SC-01 | `charger` | Sans fichier | aucun `data/sync.properties` | configuration vide, non configurée, synchro auto désactivée | Réussi |
| SC-02 | `sauvegarder`, `charger` | Aller-retour | URL, clé, synchro auto, dernière synchro | les 4 valeurs relues, configuration valide | Réussi |
| SC-03 | `sauvegarder` | Espaces | URL et clé entourées d'espaces | valeurs relues sans espaces | Réussi |
| SC-04 | `sauvegarder` | Valeurs `null` | URL, clé et dernière synchro à `null` | relues comme chaînes vides | Réussi |
| SC-05 | `charger` | Fichier sans clé | fichier contenant seulement un commentaire | valeurs par défaut | Réussi |
| SC-06 | `estConfigure` | URL et clé obligatoires | URL seule, clé blanche, les deux, URL blanche | faux, faux, vrai, faux | Réussi |
| SC-07 | `FORMAT_DATE` | Format de date | 4 novembre 2026, 10 h 01 | `04/11/2026 10:01` | Réussi |
 
### Classe `SupabaseClientTest`
 
| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| SB-01 | `recuperer` | Requête de lecture | table `epreuves`, select `*,epreuve_parametres(*)` | GET `/rest/v1/epreuves`, paramètre `select` encodé, 2 lignes relues | Réussi |
| SB-02 | tous les appels | En-têtes | clé `cle-secrete` | `apikey`, `Authorization: Bearer …` et `Content-Type: application/json` | Réussi |
| SB-03 | constructeur | URL terminée par « / » | `http://…/` | chemin `/rest/v1/pilotes`, sans double barre | Réussi |
| SB-04 | `recuperer` | Erreur HTTP avec JSON | code 401, message `Invalid API key` | `RuntimeException` avec la table, le code et le message | Réussi |
| SB-05 | `recuperer` | Erreur HTTP sans JSON | code 500, corps `Bad gateway` | `RuntimeException` avec le code et le corps brut | Réussi |
| SB-06 | `recuperer` | Serveur injoignable | serveur arrêté | exception (pas de réponse silencieuse) | Réussi |
| SB-07 | `envoyer` | Upsert | ligne `uuid`/`nom`, colonne de conflit `uuid` | POST, `on_conflict=uuid`, `Prefer` avec `merge-duplicates` et `return=representation`, corps = tableau d'une ligne, ligne renvoyée (id 5) | Réussi |
| SB-08 | `envoyer` | Réponse vide | serveur renvoyant `[]` | `RuntimeException` « aucune ligne » avec le nom de la table | Réussi |
| SB-09 | `envoyer` | Erreur HTTP | code 409, `duplicate key` | `RuntimeException` avec 409 et le message | Réussi |
| SB-10 | `supprimerOu` | Suppression | filtre `epreuve_id=eq.12` | DELETE `/rest/v1/resultats?epreuve_id=eq.12` | Réussi |
| SB-11 | `supprimerOu` | Refus du serveur | code 403 | `RuntimeException` avec 403 et « suppression » | Réussi |
| SB-12 | `inserer` | Tableau vide | `[]` | aucune requête envoyée | Réussi |
| SB-13 | `inserer` | Insertion simple | 2 lignes | POST `/rest/v1/historique_points`, sans paramètre ni en-tête `Prefer`, 2 lignes envoyées | Réussi |

### Classe `XlsxTest`

| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| XL-01 | `ecrire`, `lire` | Écriture puis relecture | feuille `Épreuve : 1/2` avec `=1+1 <é&>`, nombre `12.0`, cellule vide et entier `3` | relecture identique : `=1+1 <é&>` reste du texte, `12.0` devient `12`, vide devient `""` ; caractères spéciaux XML conservés | Réussi |
| XL-02 | `lire` | Fichier qui n'est pas un classeur | fichier texte `nom;prenom` nommé `.xlsx` | `IOException` | Réussi |

### Classe `ImportPilotesServiceTest`
 
| ID | Fonction | Objectif | Entrée | Résultat attendu | Statut |
|---|---|---|---|---|---|
| IM-01 | `lireAnnee` | Formats d'année de naissance | `1990`, `12/03/1990`, `1990-03-12`, `32944` (date Excel), `trente` | 1990 pour les 4 premiers ; `IllegalArgumentException` pour `trente` | Réussi |
| IM-02 | `importer` | Colonnes obligatoires absentes | première ligne `Nom`, `Prénom` (sans licence) | `IllegalArgumentException` | Réussi |

## 8. Limites connues et suite

**Limites actuelles**
 
- Les services sont testés avec de faux DAO, et les DAO avec une vraie base : aucun test ne vérifie encore les deux ensemble.
- CS-03 attend une `Exception` générique : à préciser avec l'exception réelle d'exp4j.
- Les tests de barème vérifient l'état des objets, pas les appels à `resultatDAO.enregistrer` (pas de `verify`).
- DI-05 accepte deux comportements (suppression en cascade ou refus) : le comportement attendu du schéma reste à fixer.
- Les tests de `ExportPdfService` comptent les pages en cherchant `/Type /Page` : cela suppose un PDF non compressé. Ils ne vérifient pas le texte affiché dans le PDF.
- `UtilisateurDAOTest` utilise le premier rôle de l'énumération `Role` : les rôles ne sont pas testés séparément.
- `DatabaseManager` : seul le dossier de données est testé (pas l'ouverture réelle de la base ni la création du schéma).
- `CategorieConfig` : la lecture du fichier `data/categories.properties` n'est pas testée (la règle est injectée avec `definirRegle`).
- `mockConstruction` est un contournement : l'injection des DAO par le constructeur serait plus propre.
- `SyncConfigTest` utilise le vrai chemin `data/sync.properties` (relatif au dossier de lancement de Maven) : il remet le fichier d'origine après chaque test, mais un arrêt brutal de la machine en plein test pourrait le laisser supprimé.
- `SupabaseClientTest` vérifie le protocole HTTP contre un serveur local, pas contre le vrai Supabase : les politiques de sécurité (RLS) et les contraintes réelles de la base en ligne ne sont pas testées.

**À traiter ensuite**
 
- Corriger le bug de `erreursHoraires` puis réactiver PL-12.
- Tests de `SyncService` (envoi, réception, suppressions), en réutilisant le serveur HTTP local de `SupabaseClientTest`, et de l'application mobile.
- Tests des contrôleurs JavaFX et de `SceneManager` (TestFX).
- Tests d'intégration services + DAO sur la base H2 en mémoire.
