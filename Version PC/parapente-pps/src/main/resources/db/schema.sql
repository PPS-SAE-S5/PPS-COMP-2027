-- ============================================================
-- Schéma de la base locale H2 - Championnat France Pompiers Parapente
-- Ce script est rejoué à chaque démarrage (CREATE TABLE IF NOT EXISTS)
-- ============================================================

-- Utilisateurs de l'application (comptes de connexion)
CREATE TABLE IF NOT EXISTS utilisateurs (
    id              INT AUTO_INCREMENT PRIMARY KEY,
    identifiant     VARCHAR(100) NOT NULL UNIQUE,
    mot_de_passe    VARCHAR(256) NOT NULL,   -- haché SHA-256
    role            VARCHAR(40)  NOT NULL,   -- ADMINISTRATEUR, RESPONSABLE_EPREUVE, BENEVOLE, PILOTE, COMITE_PILOTES
    pilote_id       INT NULL,                -- si le compte est lié à un pilote
    actif           BOOLEAN NOT NULL DEFAULT TRUE
);

-- Pilotes (informations d'inscription au championnat)
CREATE TABLE IF NOT EXISTS pilotes (
    id                  INT AUTO_INCREMENT PRIMARY KEY,
    numero_licence      VARCHAR(50) NOT NULL UNIQUE,
    nom                 VARCHAR(100) NOT NULL,
    prenom              VARCHAR(100) NOT NULL,
    departement         VARCHAR(150),
    poids               DOUBLE,
    email               VARCHAR(150),
    annee_naissance     INT,
    categorie           VARCHAR(50),
    date_inscription    TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Épreuves (créées librement par le Responsable de l'épreuve)
CREATE TABLE IF NOT EXISTS epreuves (
    id                  INT AUTO_INCREMENT PRIMARY KEY,
    nom                 VARCHAR(150) NOT NULL,
    description         VARCHAR(1000),
    mode_calcul         VARCHAR(20) NOT NULL DEFAULT 'FORMULE', -- FORMULE ou BAREME
    formule             VARCHAR(500),           -- utilisé si mode_calcul = FORMULE (ex: 100 - temps*2 + nbrBalises*10)
    valeur_cle          VARCHAR(100),           -- utilisé si mode_calcul = BAREME : variable servant à classer les pilotes
    sens_classement     VARCHAR(4) DEFAULT 'ASC', -- ASC (plus petit = meilleur, ex: temps) ou DESC (plus grand = meilleur)
    afficher_classement BOOLEAN NOT NULL DEFAULT TRUE,  -- case à cocher : rendre public le classement de cette épreuve
    compte_dans_general BOOLEAN NOT NULL DEFAULT TRUE,  -- l'épreuve compte-t-elle dans le classement général ?
    actif               BOOLEAN NOT NULL DEFAULT TRUE,
    ordre               INT DEFAULT 0,
    date_creation       TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Paramètres/variables saisissables pour chaque épreuve (définis dynamiquement par le responsable)
-- Ex: pour "Marche & Vol" -> variables: tempsMarche, poidsSac, nbrBalises
CREATE TABLE IF NOT EXISTS epreuve_parametres (
    id              INT AUTO_INCREMENT PRIMARY KEY,
    epreuve_id      INT NOT NULL,
    nom_variable    VARCHAR(60) NOT NULL,   -- identifiant utilisé dans la formule (sans espace, ex: "temps")
    label           VARCHAR(150) NOT NULL,  -- libellé affiché à la saisie (ex: "Temps de marche (min)")
    unite           VARCHAR(30),
    obligatoire     BOOLEAN DEFAULT TRUE,
    ordre           INT DEFAULT 0,
    FOREIGN KEY (epreuve_id) REFERENCES epreuves(id) ON DELETE CASCADE
);

-- Barème de points par rang (utilisé si mode_calcul = BAREME)
-- Ex: rang 1 -> 100 pts, rang 2 -> 90 pts, ...
CREATE TABLE IF NOT EXISTS bareme_points (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    epreuve_id  INT NOT NULL,
    rang        INT NOT NULL,
    points      DOUBLE NOT NULL,
    FOREIGN KEY (epreuve_id) REFERENCES epreuves(id) ON DELETE CASCADE,
    UNIQUE(epreuve_id, rang)
);

-- Inscription d'un pilote à une épreuve (permet de savoir qui doit passer l'épreuve)
CREATE TABLE IF NOT EXISTS inscriptions_epreuve (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    pilote_id   INT NOT NULL,
    epreuve_id  INT NOT NULL,
    FOREIGN KEY (pilote_id) REFERENCES pilotes(id) ON DELETE CASCADE,
    FOREIGN KEY (epreuve_id) REFERENCES epreuves(id) ON DELETE CASCADE,
    UNIQUE(pilote_id, epreuve_id)
);

-- Résultats saisis (valeurs brutes + points calculés)
CREATE TABLE IF NOT EXISTS resultats (
    id              INT AUTO_INCREMENT PRIMARY KEY,
    epreuve_id      INT NOT NULL,
    pilote_id       INT NOT NULL,
    valeurs_json    VARCHAR(2000),   -- ex: {"temps": 812, "nbrBalises": 6}
    points          DOUBLE DEFAULT 0,
    disqualifie     BOOLEAN DEFAULT FALSE,  -- sécurité : 0 pt si problème de sécurité
    saisi_par       VARCHAR(100),
    date_saisie     TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (epreuve_id) REFERENCES epreuves(id) ON DELETE CASCADE,
    FOREIGN KEY (pilote_id) REFERENCES pilotes(id) ON DELETE CASCADE,
    UNIQUE(epreuve_id, pilote_id)
);

-- Compte administrateur par défaut créé au premier lancement (identifiant: admin / mdp: admin123)
-- Créé seulement s'il n'existe pas : son mot de passe n'est plus remis à admin123 à chaque lancement.
-- Pas d'id imposé : avec H2 2.x, un id inséré à la main ne fait pas avancer le compteur AUTO_INCREMENT,
-- et le compte suivant (invité) recevait aussi l'id 1 : l'application plantait sur une base neuve.
-- 07/12/2026 IMPORTANT : RETIRER LA CREATION DU COMPTE ADMIN QUAND ON AURA LA RELEASE FINALE
INSERT INTO utilisateurs (identifiant, mot_de_passe, role, actif)
SELECT 'admin', '240be518fabd2724ddb6f04eeb1da5967448d7e831c08c8fa822809f74c720a9', 'ADMINISTRATEUR', TRUE
WHERE NOT EXISTS (SELECT 1 FROM utilisateurs WHERE LOWER(identifiant) = 'admin');

-- Compte invité par défaut (identifiant: invité / mdp: invitationPPS), utilisé par le bouton "Non, je veux uniquement suivre le classement"
MERGE INTO utilisateurs (identifiant, mot_de_passe, role, actif) KEY(identifiant)
VALUES ('invité', '26767f9b3ea850a91cf7c1b4492b3969f269465c60f9ef3625059b2298cadb7e', 'PILOTE', TRUE);

-- ============================================================
-- Colonnes de synchronisation Supabase (version 0.3)
-- Ajoutées avec IF NOT EXISTS : ne modifie rien chez ceux qui n'utilisent pas la synchronisation.
-- "uuid" = identifiant stable partagé entre tous les appareils (contrairement à l'id local qui
--          recommence à 1 sur chaque appareil et ne peut donc pas servir à les faire correspondre).
-- "updated_at" = sert à savoir, entre deux appareils, quelle version d'une ligne est la plus récente.
-- "supabase_id" (uniquement sur pilotes et epreuves) = mémorise l'id numérique attribué par Supabase,
--          nécessaire pour renseigner les clés étrangères (epreuve_id, pilote_id) lors de l'envoi des
--          épreuves, barèmes, inscriptions et résultats liés.
-- ============================================================

ALTER TABLE utilisateurs ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP;
UPDATE utilisateurs SET updated_at = CURRENT_TIMESTAMP WHERE updated_at IS NULL;
ALTER TABLE utilisateurs ALTER COLUMN updated_at SET DEFAULT CURRENT_TIMESTAMP;

-- compte créé ou modifié sur cet ordinateur et pas encore envoyé en ligne.
ALTER TABLE utilisateurs ADD COLUMN IF NOT EXISTS a_envoyer BOOLEAN DEFAULT FALSE;

-- Compte créé sur cet ordinateur et jamais envoyé : à l'envoi, il est AJOUTÉ en ligne seulement si
-- l'identifiant n'y existe pas déjà (sinon il resterait en attente, pour ne jamais remplacer un compte existant).
-- La vérification des comptes au démarrage ne le supprime pas et ne le modifie pas tant qu'il n'est pas envoyé.
ALTER TABLE utilisateurs ADD COLUMN IF NOT EXISTS a_creer BOOLEAN DEFAULT FALSE;

ALTER TABLE pilotes ALTER COLUMN IF EXISTS caserne RENAME TO departement;
ALTER TABLE pilotes ADD COLUMN IF NOT EXISTS uuid VARCHAR(36);
ALTER TABLE pilotes ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP;
ALTER TABLE pilotes ADD COLUMN IF NOT EXISTS supabase_id INT;
UPDATE pilotes SET uuid = RANDOM_UUID() WHERE uuid IS NULL;
UPDATE pilotes SET updated_at = CURRENT_TIMESTAMP WHERE updated_at IS NULL;
ALTER TABLE pilotes ALTER COLUMN uuid SET DEFAULT RANDOM_UUID();
ALTER TABLE pilotes ALTER COLUMN updated_at SET DEFAULT CURRENT_TIMESTAMP;

ALTER TABLE epreuves ADD COLUMN IF NOT EXISTS uuid VARCHAR(36);
ALTER TABLE epreuves ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP;
ALTER TABLE epreuves ADD COLUMN IF NOT EXISTS supabase_id INT;
UPDATE epreuves SET uuid = RANDOM_UUID() WHERE uuid IS NULL;
UPDATE epreuves SET updated_at = CURRENT_TIMESTAMP WHERE updated_at IS NULL;
ALTER TABLE epreuves ALTER COLUMN uuid SET DEFAULT RANDOM_UUID();
ALTER TABLE epreuves ALTER COLUMN updated_at SET DEFAULT CURRENT_TIMESTAMP;

ALTER TABLE epreuve_parametres ADD COLUMN IF NOT EXISTS uuid VARCHAR(36);
ALTER TABLE epreuve_parametres ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP;
UPDATE epreuve_parametres SET uuid = RANDOM_UUID() WHERE uuid IS NULL;
UPDATE epreuve_parametres SET updated_at = CURRENT_TIMESTAMP WHERE updated_at IS NULL;
ALTER TABLE epreuve_parametres ALTER COLUMN uuid SET DEFAULT RANDOM_UUID();
ALTER TABLE epreuve_parametres ALTER COLUMN updated_at SET DEFAULT CURRENT_TIMESTAMP;

ALTER TABLE bareme_points ADD COLUMN IF NOT EXISTS uuid VARCHAR(36);
ALTER TABLE bareme_points ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP;
UPDATE bareme_points SET uuid = RANDOM_UUID() WHERE uuid IS NULL;
UPDATE bareme_points SET updated_at = CURRENT_TIMESTAMP WHERE updated_at IS NULL;
ALTER TABLE bareme_points ALTER COLUMN uuid SET DEFAULT RANDOM_UUID();
ALTER TABLE bareme_points ALTER COLUMN updated_at SET DEFAULT CURRENT_TIMESTAMP;

ALTER TABLE inscriptions_epreuve ADD COLUMN IF NOT EXISTS uuid VARCHAR(36);
ALTER TABLE inscriptions_epreuve ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP;
UPDATE inscriptions_epreuve SET uuid = RANDOM_UUID() WHERE uuid IS NULL;
UPDATE inscriptions_epreuve SET updated_at = CURRENT_TIMESTAMP WHERE updated_at IS NULL;
ALTER TABLE inscriptions_epreuve ALTER COLUMN uuid SET DEFAULT RANDOM_UUID();
ALTER TABLE inscriptions_epreuve ALTER COLUMN updated_at SET DEFAULT CURRENT_TIMESTAMP;

ALTER TABLE resultats ADD COLUMN IF NOT EXISTS uuid VARCHAR(36);
ALTER TABLE resultats ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP;
UPDATE resultats SET uuid = RANDOM_UUID() WHERE uuid IS NULL;
UPDATE resultats SET updated_at = CURRENT_TIMESTAMP WHERE updated_at IS NULL;
ALTER TABLE resultats ALTER COLUMN uuid SET DEFAULT RANDOM_UUID();
ALTER TABLE resultats ALTER COLUMN updated_at SET DEFAULT CURRENT_TIMESTAMP;

-- Résultat saisi ou modifié sur cet ordinateur et pas encore envoyé en ligne
-- Vrai pour les résultats déjà présents : on ne sait pas s'ils ont été envoyés (une synchronisation suffit)
ALTER TABLE resultats ADD COLUMN IF NOT EXISTS a_envoyer BOOLEAN DEFAULT TRUE;

-- ============================================================
-- "catégorie" (texte libre) remplacé par "genre" (Homme / Femme) - version 0.4
-- ============================================================
ALTER TABLE pilotes ADD COLUMN IF NOT EXISTS genre VARCHAR(10);
-- (L'ancienne colonne texte libre "categorie" était supprimée ici. Le nom est réutilisé
--  à partir de la version 0.6 pour la catégorie POMPIER / OPEN : voir plus bas.)

-- ============================================================
-- Planning : journees > ateliers > epreuves - version 0.5
-- Une journee contient des ateliers (repartis sur le matin ou l'apres-midi),
-- un atelier regroupe plusieurs epreuves. Une epreuve n'appartient qu'a UN seul atelier.
-- "uuid" et "updated_at" servent a la synchronisation Supabase (meme principe que les autres tables).
-- ============================================================
CREATE TABLE IF NOT EXISTS journees (
    id              INT AUTO_INCREMENT PRIMARY KEY,
    uuid            VARCHAR(36) DEFAULT RANDOM_UUID() NOT NULL UNIQUE,
    nom             VARCHAR(100) NOT NULL,
    date_journee    DATE NULL,
    ordre           INT DEFAULT 0,
    updated_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS ateliers (
    id              INT AUTO_INCREMENT PRIMARY KEY,
    uuid            VARCHAR(36) DEFAULT RANDOM_UUID() NOT NULL UNIQUE,
    journee_id      INT NOT NULL,
    nom             VARCHAR(150) NOT NULL,
    creneau         VARCHAR(20) NOT NULL DEFAULT 'MATIN',   -- MATIN ou APRES_MIDI
    heure_debut     VARCHAR(5),                             -- format HH:mm
    heure_fin       VARCHAR(5),                             -- format HH:mm
    lieu            VARCHAR(150),
    responsable     VARCHAR(150),
    ordre           INT DEFAULT 0,
    updated_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (journee_id) REFERENCES journees(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS atelier_epreuves (
    id              INT AUTO_INCREMENT PRIMARY KEY,
    atelier_id      INT NOT NULL,
    epreuve_id      INT NOT NULL,
    ordre           INT DEFAULT 0,                          -- ordre de passage dans l'atelier
    FOREIGN KEY (atelier_id) REFERENCES ateliers(id) ON DELETE CASCADE,
    FOREIGN KEY (epreuve_id) REFERENCES epreuves(id) ON DELETE CASCADE,
    UNIQUE(epreuve_id)
);

-- ============================================================
-- Bouton « Actualiser » du planning (synchronisation des journées et ateliers)
-- "en_ligne" : la journée / l'atelier est déjà dans la base en ligne (reçu ou envoyé). S'il n'y est plus
--              ensuite, c'est qu'un autre appareil l'a supprimé : il est supprimé ici aussi.
-- "planning_suppressions" : journées / ateliers supprimés sur cet ordinateur et pas encore supprimés en ligne.
-- ============================================================
ALTER TABLE journees ADD COLUMN IF NOT EXISTS en_ligne BOOLEAN DEFAULT FALSE;
ALTER TABLE ateliers ADD COLUMN IF NOT EXISTS en_ligne BOOLEAN DEFAULT FALSE;

CREATE TABLE IF NOT EXISTS planning_suppressions (
    uuid            VARCHAR(36) PRIMARY KEY,
    type            VARCHAR(10) NOT NULL                    -- JOURNEE ou ATELIER
);

-- ============================================================
-- Catégories pompier / open
-- "numero_pilote" : numéro attribué par l'organisation (facultatif, unique s'il est renseigné).
-- "categorie"     : POMPIER (participe au championnat) ou OPEN (classé, mais hors championnat).
--                   Déduite du numéro de pilote à l'inscription (règle dans data/categories.properties).
-- Les pilotes déjà enregistrés passent en POMPIER, une ancienne valeur texte libre est remplacée.
-- ============================================================
ALTER TABLE pilotes ADD COLUMN IF NOT EXISTS numero_pilote INT;
CREATE UNIQUE INDEX IF NOT EXISTS ux_pilotes_numero_pilote ON pilotes(numero_pilote);
ALTER TABLE pilotes ADD COLUMN IF NOT EXISTS categorie VARCHAR(10) DEFAULT 'POMPIER';
UPDATE pilotes SET categorie = 'POMPIER' WHERE categorie IS NULL OR categorie NOT IN ('POMPIER', 'OPEN');
ALTER TABLE pilotes ALTER COLUMN categorie SET DEFAULT 'POMPIER';
ALTER TABLE pilotes ALTER COLUMN categorie SET NOT NULL;

-- ============================================================
-- Historique des modifications de points (traçabilité) - version 0.7
-- Journal en lecture seule : l'application ne fait QUE des INSERT et des SELECT sur cette table
-- (aucune méthode de modification ou de suppression dans HistoriqueDAO).
-- Volontairement SANS clé étrangère : l'historique doit survivre à la suppression d'une épreuve,
-- d'un pilote ou d'un résultat (les autres tables utilisent ON DELETE CASCADE).
-- Les noms (pilote, épreuve, catégorie) sont donc recopiés au moment de l'action.
-- "uuid" : identifiant stable, clé de la synchronisation Supabase (simple union des lignes).
-- ============================================================
CREATE TABLE IF NOT EXISTS historique_points (
    id              INT AUTO_INCREMENT PRIMARY KEY,
    uuid            VARCHAR(36) DEFAULT RANDOM_UUID() NOT NULL UNIQUE,
    date_action     TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    auteur          VARCHAR(100),           -- identifiant de l'utilisateur connecté
    auteur_role     VARCHAR(40),            -- ADMINISTRATEUR, BENEVOLE, COMITE_PILOTES...
    pilote_licence  VARCHAR(50),
    pilote_nom      VARCHAR(220),
    epreuve_uuid    VARCHAR(36),
    epreuve_nom     VARCHAR(150),
    categorie       VARCHAR(30),            -- ex : Pompier-H, Open-F
    type_action     VARCHAR(20) NOT NULL,   -- SAISIE, MODIFICATION, DISQUALIFICATION, RECALCUL_BAREME, SUPPRESSION
    points_avant    DOUBLE,                 -- NULL pour une première saisie
    points_apres    DOUBLE,
    motif           VARCHAR(500),           -- ex : Descente dangereuse
    valeurs_json    VARCHAR(2000)           -- valeurs saisies après l'action
);
CREATE INDEX IF NOT EXISTS ix_historique_points_date ON historique_points(date_action);

-- Ligne écrite sur cet ordinateur et pas encore envoyée dans la table historique_points en ligne.
-- Les lignes déjà présentes avant cette colonne sont envoyées à la prochaine synchronisation des scores.
ALTER TABLE historique_points ADD COLUMN IF NOT EXISTS a_envoyer BOOLEAN DEFAULT TRUE
