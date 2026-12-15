# PPS Championnat --- Explication de la base de données


Chaque table et chaque colonne : ce qu'elles contiennent et à quoi elles
servent.

> **À qui s'adresse ce document ?** À toute personne qui veut comprendre
> où sont rangées les informations de l'application : l'association, les
> enseignants et les futurs développeurs.
>
> Les parties 1 et 2 sont accessibles sans connaissance technique. La
> partie 3 constitue la référence détaillée table par table.

---

## Table des matières
- [1. Vue d'ensemble](#1-vue-densemble)
- [2. Comment les tables sont liées](#2-comment-les-tables-sont-liées)
- [3. Référence table par table](#3-référence-table-par-table)
- [4. La base en ligne (Supabase)](#4-la-base-en-ligne-supabase)
- [5. Valeurs possibles](#5-valeurs-possibles)

---

### Où sont les données ?
* **Sur le téléphone / PC :** Une base SQLite, gérée par la bibliothèque **Room**. Elle contient **11 tables**. C'est elle que l'application lit et écrit en permanence : **tout fonctionne donc sans Internet**.
* **En ligne :** Une base **Supabase (PostgreSQL)**, partagée avec la version PC et les autres téléphones. Elle sert à échanger les données entre appareils.

La synchronisation copie des informations entre les deux bases, à la demande (écran *« Synchronisation en ligne »* ou bouton de l'écran de saisie).


### Quelques mots utiles

| Mot | Signification |
| :--- | :--- |
| **Table** | Un tableau de la base : une table par type d'information (les pilotes, les épreuves…). Chaque ligne est un élément (un pilote, une épreuve…). |
| **Colonne** | Une information d'une ligne : le nom d'un pilote, le poids, la date… |
| **id** | Numéro interne attribué automatiquement à chaque ligne (`1`, `2`, `3`…). Il sert aux liens entre tables. Il n'a pas de sens pour l'utilisateur. |
| **Clé étrangère** | Une colonne qui contient l'`id` d'une ligne d'une autre table. Exemple : la colonne `piloteId` d'un résultat dit *« ce résultat appartient au pilote numéro 12 »*. |
| **Suppression en cascade** | Quand on supprime une ligne, les lignes qui en dépendent sont supprimées avec elle (exemple : supprimer un pilote supprime ses résultats). |
| **Unique** | Deux lignes ne peuvent pas avoir la même valeur dans cette colonne (exemple : deux pilotes ne peuvent pas avoir le même numéro de licence). |
| **Facultatif (NULL)** | La colonne peut rester vide. |
| **uuid** | Identifiant universel d'une ligne (une longue suite de lettres et de chiffres). Contrairement à l'`id`, il est identique sur tous les appareils : c'est lui qui permet de reconnaître la même épreuve sur deux téléphones. |
| **updatedAt** | Date et heure de la dernière modification (en millisecondes depuis 1970). La synchronisation s'en sert pour savoir quelle version est la plus récente. |


### Les 11 tables en un coup d'œil

| Table | Ce qu'elle contient | Groupe |
| :--- | :--- | :--- |
| `pilotes` | Les participants : licence, nom, prénom, dossard, catégorie, département, poids, genre… | Pilotes et épreuves |
| `epreuves` | Les épreuves du championnat et la manière de calculer les points. | Pilotes et épreuves |
| `epreuve_parametres` | Les variables à saisir pour une épreuve (temps, distance, nombre de balises…). | Pilotes et épreuves |
| `bareme_points` | Pour les épreuves au barème : combien de points donne chaque rang. | Pilotes et épreuves |
| `inscriptions` | Quel pilote participe à quelle épreuve. | Pilotes et épreuves |
| `resultats` | Les valeurs saisies pour chaque pilote et chaque épreuve, et les points obtenus. | Pilotes et épreuves |
| `journees` | Les journées de la compétition. | Planning |
| `ateliers` | Les ateliers d'une journée (matin ou après-midi), avec horaires, lieu et responsable. | Planning |
| `atelier_epreuves` | Les épreuves rangées dans chaque atelier, dans l'ordre de passage. | Planning |
| `utilisateurs` | Les comptes pour se connecter à l'application et leur rôle. | Comptes et journal |
| `historique_points` | Le journal de toutes les saisies, modifications et recalculs de points. | Comptes et journal |

---

## 2. Comment les tables sont liées

Le schéma ci-dessous montre les liens. Une flèche de **A** vers **B** veut dire : une ligne de A contient l'identifiant d'une ligne de B. Les flèches pleines sont de vrais liens contrôlés par la base ; les flèches en pointillés sont de simples repères.

```mermaid
flowchart LR
    subgraph PE ["Pilotes et épreuves"]
        direction LR
        resultats["resultats<br/>(valeurs saisies et points)"]
        inscriptions["inscriptions<br/>(qui passe quelle épreuve)"]
        epreuve_parametres["epreuve_parametres<br/>(variables à saisir)"]
        bareme_points["bareme_points<br/>(points selon le rang)"]
        
        pilotes["pilotes<br/>(les participants)"]
        epreuves["epreuves<br/>(les épreuves)"]

        resultats -->|piloteId| pilotes
        resultats -->|epreuveId| epreuves
        inscriptions -->|piloteId| pilotes
        inscriptions -->|epreuveId| epreuves
        epreuve_parametres -->|epreuveId| epreuves
        bareme_points -->|epreuveId| epreuves
    end

    subgraph CJ ["Comptes et journal"]
        direction LR
        utilisateurs["utilisateurs<br/>(comptes de connexion)"]
        historique_points["historique_points<br/>(journal des points)"]
    end

    subgraph PL ["Planning"]
        direction LR
        atelier_epreuves["atelier_epreuves<br/>(épreuves d'un atelier)"]
        ateliers["ateliers<br/>(matin / après-midi)"]
        journees["journees<br/>(les jours)"]

        atelier_epreuves -->|atelierId| ateliers
        ateliers -->|journeeId| journees
    end

    utilisateurs -.->|"piloteId (simple repère)"| pilotes
    historique_points -.->|"copie des noms, pas de lien"| epreuves
    atelier_epreuves -->|epreuveId| epreuves
```

### Ce qui se passe quand on supprime quelque chose

| On supprime… | …et la base supprime aussi |
| :--- | :--- |
| **Un pilote** | Ses inscriptions et ses résultats. |
| **Une épreuve** | Ses variables, son barème, ses inscriptions, ses résultats et sa place dans un atelier. |
| **Une journée** | Ses ateliers, et la place des épreuves dans ces ateliers. Les épreuves elles-mêmes ne sont pas supprimées : elles redeviennent « à placer ». |
| **Un atelier** | La liste de ses épreuves. Les épreuves elles-mêmes ne sont pas supprimées. |
| **Un compte** | Rien d'autre : les comptes ne sont reliés à aucune autre table par un lien contrôlé. |

> **Note :** L'historique des points (`historique_points`) n'est jamais supprimé automatiquement : il garde une copie des noms (pilote, épreuve) pour rester lisible même après une suppression.

---

## 3. Référence table par table

Pour chaque table : à quoi elle sert, la liste de ses colonnes, puis ce que provoque la suppression d'une ligne. La colonne **« Règles »** indique si la valeur est obligatoire, unique ou facultative.

### 3.1 `pilotes`
Les participants au championnat.
* Un pilote est reconnu par son **numéro de licence** (unique). C'est la clé utilisée par l'import Excel et par la synchronisation.
* Le numéro de pilote (dossard) est attribué par l'association. Plusieurs pilotes peuvent ne pas en avoir encore, mais deux pilotes ne peuvent pas avoir le même.
* La catégorie `OPEN` signifie hors championnat : ces pilotes sont classés à part dans les filtres de classement.

| Colonne | Type | Ce que contient la colonne | Règles |
| :--- | :--- | :--- | :--- |
| `id` | Entier | Numéro interne du pilote. | Clé primaire, automatique |
| `numeroLicence` | Texte | Numéro de licence du pilote. Il identifie le pilote. | Obligatoire, unique |
| `nom` | Texte | Nom de famille. | Obligatoire |
| `prenom` | Texte | Prénom. | Obligatoire |
| `departement` | Texte | Département (ou région) du pilote. Texte libre. | Facultatif |
| `poids` | Nombre décimal | Poids en kilogrammes. Peut être utilisé dans les formules de calcul des épreuves (variable `poidsPilote`). | Facultatif |
| `email` | Texte | Adresse email. | Facultatif |
| `anneeNaissance` | Entier | Année de naissance. L'âge calculé (variable `age`) peut être utilisé dans les formules. | Facultatif |
| `genre` | Texte | `Homme` ou `Femme`. Sert aux classements Hommes / Femmes. | Facultatif |
| `numeroPilote` | Entier | Numéro de dossard. | Facultatif, unique |
| `categorie` | Texte | `POMPIER` (dans le championnat) ou `OPEN` (hors championnat). | Par défaut `POMPIER` |
| `updatedAt` | Entier | Date de dernière modification (synchronisation). | Automatique |
| `supabaseId` | Entier | Numéro de ce pilote dans la base en ligne. Mémorisé après un envoi, il sert à relier les inscriptions et les résultats en ligne. | Facultatif, technique |

* **Si on supprime une ligne :** ses inscriptions et ses résultats sont supprimés avec lui.

---

### 3.2 `epreuves`
Les épreuves du championnat, et la manière dont les points sont calculés.
* En mode `FORMULE`, les points sont le résultat d'une formule mathématique (par exemple `100 - temps*2`) qui utilise les variables saisies.
* En mode `BAREME`, on classe les pilotes selon une variable, puis on donne des points selon le rang (voir la table `bareme_points`).

| Colonne | Type | Ce que contient la colonne | Règles |
| :--- | :--- | :--- | :--- |
| `id` | Entier | Numéro interne de l'épreuve. | Clé primaire, automatique |
| `nom` | Texte | Nom de l'épreuve. | Obligatoire |
| `description` | Texte | Description ou consignes. | Facultatif |
| `modeCalcul` | Texte | `FORMULE` ou `BAREME`. | Obligatoire |
| `formule` | Texte | La formule de calcul des points (mode `FORMULE`). Elle utilise les noms des variables de l'épreuve, plus `age` et `poidsPilote`. | Facultatif |
| `valeurCle` | Texte | Mode `BAREME` : nom de la variable qui sert à classer les pilotes. | Facultatif |
| `sensClassement` | Texte | `ASC` : la plus petite valeur est classée première (un temps). `DESC` : la plus grande est première (une distance, un score). | Obligatoire |
| `afficherClassement` | Oui / non | Si oui, l'épreuve a son propre classement affiché. | Obligatoire |
| `compteDansGeneral` | Oui / non | Si oui, les points de l'épreuve comptent dans le classement général. | Obligatoire |
| `actif` | Oui / non | Une épreuve inactive n'est plus proposée à la saisie. | Obligatoire |
| `ordre` | Entier | Position d'affichage de l'épreuve. | Obligatoire |
| `uuid` | Texte | Identifiant universel, identique sur tous les appareils. Il reconnaît la même épreuve sur deux téléphones. | Automatique |
| `updatedAt` | Entier | Date de dernière modification (synchronisation). | Automatique |
| `supabaseId` | Entier | Numéro de cette épreuve dans la base en ligne. | Facultatif, technique |

* **Si on supprime une ligne :** ses variables, son barème, ses inscriptions, ses résultats et sa place dans un atelier sont supprimés avec elle.

---

### 3.3 `epreuve_parametres`
Les variables à saisir pour une épreuve : ce que le bénévole renseigne pour chaque pilote.
* *Exemple :* pour une épreuve d'atterrissage, les variables pourraient être `distance` (en mètres) et `penalites` (en points).

| Colonne | Type | Ce que contient la colonne | Règles |
| :--- | :--- | :--- | :--- |
| `id` | Entier | Numéro interne. | Clé primaire, automatique |
| `epreuveId` | Entier | L'épreuve concernée. | Lien vers `epreuves`, cascade |
| `nomVariable` | Texte | Nom technique de la variable, utilisé dans la formule (sans espace ni accent). | Obligatoire |
| `label` | Texte | Libellé affiché à l'écran de saisie. | Obligatoire |
| `unite` | Texte | Unité affichée à côté du champ (`m`, `s`, `points`…). | Facultatif |
| `obligatoire` | Oui / non | Si oui, la saisie du résultat exige cette valeur. | Par défaut oui |
| `ordre` | Entier | Ordre d'affichage dans l'écran de saisie. | Obligatoire |

---

### 3.4 `bareme_points`
Pour les épreuves en mode `BAREME` : le nombre de points donné à chaque rang.
* *Exemple :* rang 1 = 100 points, rang 2 = 90 points, rang 3 = 80 points. Un pilote classé au-delà du dernier rang défini reçoit les points du dernier rang. Un pilote disqualifié ou sans valeur reçoit 0 point.

| Colonne | Type | Ce que contient la colonne | Règles |
| :--- | :--- | :--- | :--- |
| `id` | Entier | Numéro interne. | Clé primaire, automatique |
| `epreuveId` | Entier | L'épreuve concernée. | Lien vers `epreuves`, cascade |
| `rang` | Entier | Le rang (`1` = premier). | Unique pour une épreuve |
| `points` | Nombre décimal | Les points donnés à ce rang. | Obligatoire |

---

### 3.5 `inscriptions`
Quel pilote participe à quelle épreuve.
* Quand un pilote est créé (à la main ou par l'import Excel), il est inscrit automatiquement à toutes les épreuves actives. Quand une épreuve est créée, tous les pilotes existants y sont inscrits.
* Un pilote inscrit qui n'a pas de résultat obtient 0 point pour l'épreuve dans le classement général.

| Colonne | Type | Ce que contient la colonne | Règles |
| :--- | :--- | :--- | :--- |
| `id` | Entier | Numéro interne. | Clé primaire, automatique |
| `piloteId` | Entier | Le pilote inscrit. | Lien vers `pilotes`, cascade |
| `epreuveId` | Entier | L'épreuve. | Lien vers `epreuves`, cascade |

* **Si on supprime une ligne :** le pilote ne participe plus à cette épreuve. Le même pilote ne peut pas être inscrit deux fois à la même épreuve (couple unique).

---

### 3.6 `resultats`
Ce qui a été saisi pour un pilote sur une épreuve, et les points obtenus.
* Il y a au plus un résultat par pilote et par épreuve : si on saisit à nouveau, le résultat existant est remplacé (et l'historique garde la trace).
* Les points sont calculés par l'application (formule ou barème) ; ils ne se saisissent pas à la main.

| Colonne | Type | Ce que contient la colonne | Règles |
| :--- | :--- | :--- | :--- |
| `id` | Entier | Numéro interne. | Clé primaire, automatique |
| `epreuveId` | Entier | L'épreuve. | Lien vers `epreuves`, cascade |
| `piloteId` | Entier | Le pilote. | Lien vers `pilotes`, cascade |
| `valeursJson` | Texte | Les valeurs saisies, au format JSON : nom de variable et valeur. Exemple : `{"distance":12.5,"penalites":2}`. | Obligatoire |
| `points` | Nombre décimal | Les points calculés. | Obligatoire |
| `disqualifie` | Oui / non | Si oui, le pilote est disqualifié ou a un problème de sécurité : 0 point. | Par défaut non |
| `saisiPar` | Texte | Identifiant du compte qui a saisi le résultat. | Facultatif |
| `dateSaisie` | Entier | Date de la saisie. | Automatique |
| `updatedAt` | Entier | Date de dernière modification (synchronisation). | Automatique |
| `aEnvoyer` | Oui / non | Oui tant que ce résultat n'a pas été envoyé à la base en ligne. Sert au rappel « scores à envoyer » de l'écran de saisie. | Par défaut oui |

* **Si on supprime une ligne :** ce pilote n'a plus de résultat sur cette épreuve. Un seul résultat par couple pilote + épreuve.

---

### 3.7 `historique_points`
Le journal des modifications de points : qui a fait quoi, quand, avec quel écart. Il ne se modifie jamais.
* Il garde une copie des noms et de la licence du pilote et de l'épreuve, pour rester lisible même si le pilote ou l'épreuve est supprimé plus tard : il n'y a donc volontairement aucun lien contrôlé vers les autres tables.
* **Types d'action :** `SAISIE`, `MODIFICATION`, `DISQUALIFICATION`, `RECALCUL_BAREME` (les points d'autres pilotes ont changé parce qu'un nouveau résultat a modifié le classement) et `SUPPRESSION`.

| Colonne | Type | Ce que contient la colonne | Règles |
| :--- | :--- | :--- | :--- |
| `id` | Entier | Numéro interne. | Clé primaire, automatique |
| `uuid` | Texte | Identifiant universel de la ligne : il évite qu'une ligne soit enregistrée deux fois lors d'une synchronisation. | Unique |
| `dateAction` | Entier | Date et heure de l'action. | Automatique |
| `auteur` | Texte | Identifiant du compte qui a agi. | Rempli par l'application |
| `auteurRole` | Texte | Rôle de ce compte au moment de l'action. | Rempli par l'application |
| `piloteLicence` | Texte | Licence du pilote concerné (copie). | Rempli par l'application |
| `piloteNom` | Texte | Nom complet du pilote (copie). | Rempli par l'application |
| `epreuveUuid` | Texte | Identifiant universel de l'épreuve concernée. | Rempli par l'application |
| `epreuveNom` | Texte | Nom de l'épreuve (copie). | Rempli par l'application |
| `categorie` | Texte | Catégorie du pilote (`POMPIER` ou `OPEN`) à ce moment-là. | Rempli par l'application |
| `typeAction` | Texte | Le type d'action (voir ci-dessus). | Obligatoire |
| `pointsAvant` | Nombre décimal | Points avant l'action. Vide pour une première saisie. | Facultatif |
| `pointsApres` | Nombre décimal | Points après l'action. | Facultatif |
| `motif` | Texte | Motif (par exemple de la disqualification). | Facultatif |
| `valeursJson` | Texte | Valeurs saisies, au même format que dans `resultats`. | Facultatif |
| `aEnvoyer` | Oui / non | Oui tant que cette ligne n'a pas été envoyée en ligne. | Par défaut oui |

---

### 3.8 `journees`
Les journées de la compétition.

| Colonne | Type | Ce que contient la colonne | Règles |
| :--- | :--- | :--- | :--- |
| `id` | Entier | Numéro interne. | Clé primaire, automatique |
| `uuid` | Texte | Identifiant universel (synchronisation). | Automatique |
| `nom` | Texte | Nom de la journée (exemple : `Journée 1`). | Obligatoire |
| `dateJournee` | Texte | Date au format année-mois-jour (exemple : `2027-07-25`). | Facultatif |
| `ordre` | Entier | Position d'affichage. | Obligatoire |
| `updatedAt` | Entier | Date de dernière modification. | Automatique |

* **Si on supprime une ligne :** ses ateliers sont supprimés avec elle ; les épreuves ne le sont pas.

---

### 3.9 `ateliers`
Les ateliers d'une journée. L'application exige que tous les champs soient remplis pour enregistrer un atelier.

| Colonne | Type | Ce que contient la colonne | Règles |
| :--- | :--- | :--- | :--- |
| `id` | Entier | Numéro interne. | Clé primaire, automatique |
| `uuid` | Texte | Identifiant universel (synchronisation). | Automatique |
| `journeeId` | Entier | La journée de l'atelier. | Lien vers `journees`, cascade |
| `nom` | Texte | Nom de l'atelier. | Obligatoire |
| `creneau` | Texte | `MATIN` ou `APRES_MIDI`. | Obligatoire |
| `heureDebut` | Texte | Heure de début, au format `HH:mm` (exemple : `08:30`). | Exigée par l'application |
| `heureFin` | Texte | Heure de fin, au format `HH:mm`. Elle doit être après l'heure de début. | Exigée par l'application |
| `lieu` | Texte | Lieu de l'atelier. | Exigé par l'application |
| `responsable` | Texte | Nom du responsable de l'atelier. | Exigé par l'application |
| `ordre` | Entier | Position d'affichage. | Obligatoire |
| `updatedAt` | Entier | Date de dernière modification. | Automatique |

* **Si on supprime une ligne :** la liste de ses épreuves est supprimée ; les épreuves ne le sont pas.

---

### 3.10 `atelier_epreuves`
Les épreuves rangées dans un atelier, dans l'ordre de passage. Une épreuve ne peut être que dans un seul atelier.

| Colonne | Type | Ce que contient la colonne | Règles |
| :--- | :--- | :--- | :--- |
| `id` | Entier | Numéro interne. | Clé primaire, automatique |
| `atelierId` | Entier | L'atelier. | Lien vers `ateliers`, cascade |
| `epreuveId` | Entier | L'épreuve rangée dans cet atelier. | Lien vers `epreuves`, cascade, unique |
| `ordre` | Entier | Ordre de passage dans l'atelier (`0` = premier). | Obligatoire |

---

### 3.11 `utilisateurs`
Les comptes pour se connecter à l'application.
* Un compte `admin` (administrateur) est créé automatiquement à la création de la base. Il ne peut être ni supprimé ni désactivé.
* Le mot de passe n'est jamais enregistré en clair : seule son empreinte **SHA-256** est conservée.
* **Rôles possibles :** `ADMINISTRATEUR`, `RESPONSABLE_EPREUVE`, `BENEVOLE`, `COMITE_PILOTES`, `PILOTE`. Le compte « invité » de l'accueil a le rôle `PILOTE` (accès au classement seulement).

| Colonne | Type | Ce que contient la colonne | Règles |
| :--- | :--- | :--- | :--- |
| `id` | Entier | Numéro interne. | Clé primaire, automatique |
| `identifiant` | Texte | Nom de connexion. | Obligatoire, unique |
| `motDePasse` | Texte | Empreinte SHA-256 du mot de passe. | Obligatoire |
| `role` | Texte | Le rôle du compte (liste ci-dessus). | Obligatoire |
| `piloteId` | Entier | Pilote associé au compte, s'il y en a un. Simple repère, sans lien contrôlé. | Facultatif |
| `actif` | Oui / non | Un compte désactivé ne peut plus se connecter. | Par défaut oui |
| `updatedAt` | Entier | Date de dernière modification. | Automatique |
| `aEnvoyer` | Oui / non | Oui si le compte a été créé ou modifié ici et pas encore envoyé en ligne. | Par défaut non |
| `aCreer` | Oui / non | Oui si le compte a été créé sur cet appareil et n'existe pas encore en ligne. Il n'est ajouté en ligne que si son identifiant est libre. | Par défaut non |

---

## 4. La base en ligne (Supabase)

La base en ligne a les mêmes tables, mais les noms sont écrits autrement et certains types changent. Ce qui n'est pas copié en ligne est propre au téléphone.

| Table du téléphone | Table en ligne | Remarques |
| :--- | :--- | :--- |
| `pilotes` | `pilotes` | Retrouvé par `numero_licence`.<br>**Colonnes en ligne :** `numero_licence`, `nom`, `prenom`, `departement`, `poids`, `email`, `annee_naissance`, `genre`, `categorie`, `numero_pilote`, `updated_at`.<br>**Non copié :** `supabaseId`. |
| `epreuves` | `epreuves` | Retrouvée par `uuid`.<br>**Colonnes :** `uuid`, `nom`, `description`, `mode_calcul`, `formule`, `valeur_cle`, `sens_classement`, `afficher_classement`, `compte_dans_general`, `actif`, `ordre`, `updated_at`. |
| `epreuve_parametres` | `epreuve_parametres` | **Colonnes :** `epreuve_id`, `nom_variable`, `label`, `unite`, `obligatoire`, `ordre`. |
| `bareme_points` | `bareme_points` | **Colonnes :** `epreuve_id`, `rang`, `points`. |
| `inscriptions` | `inscriptions_epreuve` | *Seule table dont le nom change.*<br>**Colonnes :** `pilote_id`, `epreuve_id`. |
| `resultats` | `resultats` | **Colonnes :** `pilote_id`, `epreuve_id`, `valeurs_json`, `points`, `disqualifie`, `saisi_par`, `updated_at`.<br>**Non copié :** `aEnvoyer`. |
| `historique_points` | `historique_points` | Retrouvé par `uuid`.<br>**Colonnes :** `uuid`, `date_action`, `auteur`, `auteur_role`, `pilote_licence`, `pilote_nom`, `epreuve_uuid`, `epreuve_nom`, `categorie`, `type_action`, `points_avant`, `points_apres`, `motif`, `valeurs_json`. |
| `journees` | `journees` | Retrouvée par `uuid`.<br>**Colonnes :** `uuid`, `nom`, `date_journee`, `ordre`, `updated_at`. |
| `ateliers` | `ateliers` | Retrouvé par `uuid`.<br>**Colonnes :** `uuid`, `journee_id`, `nom`, `creneau`, `heure_debut`, `heure_fin`, `lieu`, `responsable`, `ordre`, `updated_at`. |
| `atelier_epreuves` | `atelier_epreuves` | **Colonnes :** `atelier_id`, `epreuve_id`, `ordre`. |
| `utilisateurs` | `utilisateurs` | Retrouvé par `identifiant`.<br>**Colonnes :** `identifiant`, `mot_de_passe`, `role`, `actif`, `updated_at`.<br>**Non copiés :** `piloteId`, `aEnvoyer`, `aCreer`. |

### Ce qui change entre le téléphone et la base en ligne
* **Noms des colonnes :** `numeroLicence` sur le téléphone devient `numero_licence` en ligne (le *camelCase* devient du *snake_case*).
* **Dates :** Un nombre de millisecondes (timestamp) sur le téléphone, un horodatage ISO en ligne (colonne `updated_at`).
* **Oui / non :** `0` ou `1` sur le téléphone, `false` ou `true` en ligne.
* **Numéros internes :** L'`id` d'un pilote n'est pas le même sur le téléphone et en ligne. Les lignes sont donc retrouvées par une clé qui ne change pas : la licence pour les pilotes, l'identifiant pour les comptes, l'`uuid` pour les épreuves, les journées, les ateliers et l'historique. La colonne `supabaseId` mémorise le numéro en ligne pour relier les inscriptions et les résultats.
* **Colonnes réservées au téléphone :** `aEnvoyer`, `aCreer`, `supabaseId` et les `id` locaux.

---

## 5. Valeurs possibles

| Colonne | Valeurs | Signification |
| :--- | :--- | :--- |
| `utilisateurs.role` | `ADMINISTRATEUR`, `RESPONSABLE_EPREUVE`, `BENEVOLE`, `COMITE_PILOTES`, `PILOTE` | Ce que le compte a le droit de faire et de voir. |
| `pilotes.categorie` | `POMPIER`, `OPEN` | Dans le championnat, ou hors championnat. |
| `pilotes.genre` | `Homme`, `Femme` | Filtres de classement Hommes / Femmes. |
| `epreuves.modeCalcul` | `FORMULE`, `BAREME` | Points par formule, ou par rang selon un barème. |
| `epreuves.sensClassement` | `ASC`, `DESC` | `ASC` : la plus petite valeur gagne. `DESC` : la plus grande gagne. |
| `ateliers.creneau` | `MATIN`, `APRES_MIDI` | Moment de la journée. |
| `historique_points.typeAction` | `SAISIE`, `MODIFICATION`, `DISQUALIFICATION`, `RECALCUL_BAREME`, `SUPPRESSION` | Nature de l'action enregistrée. |
