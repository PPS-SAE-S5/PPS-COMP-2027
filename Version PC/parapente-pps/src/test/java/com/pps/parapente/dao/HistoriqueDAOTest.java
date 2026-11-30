package com.pps.parapente.dao;

import com.pps.parapente.model.Epreuve;
import com.pps.parapente.model.HistoriquePoint;
import com.pps.parapente.model.Pilote;
import com.pps.parapente.model.Resultat;
import com.pps.parapente.model.Role;
import com.pps.parapente.model.TypeActionPoints;
import com.pps.parapente.model.Utilisateur;
import com.pps.parapente.util.SessionManager;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests de HistoriqueDAO sur une base H2 en mémoire (voir DaoTestBase).
 * La classe est dans le package dao pour atteindre construireCategorie(...), package-private.
 */
class HistoriqueDAOTest extends DaoTestBase {

    private final HistoriqueDAO dao = new HistoriqueDAO();

    @AfterEach
    void fermerSession() {
        SessionManager.deconnecter();
    }

    private Resultat resultat(Pilote p, Epreuve e, double points, boolean disqualifie) {
        Resultat r = new Resultat();
        r.setPiloteId(p.getId());
        r.setEpreuveId(e.getId());
        r.setPoints(points);
        r.setDisqualifie(disqualifie);
        r.setSaisiPar("saisie.defaut");
        return r;
    }

    private HistoriquePoint uneLigne() throws SQLException {
        List<HistoriquePoint> lignes = dao.listerTous();
        assertEquals(1, lignes.size());
        return lignes.get(0);
    }

    // ---------- journaliser : détection du changement ----------

    @Test
    @DisplayName("Première saisie : une ligne SAISIE, sans points avant")
    void premiereSaisie() throws SQLException {
        Pilote p = nouveauPilote("LIC-1", "Dupont");
        Epreuve e = nouvelleEpreuve("Précision");

        dao.journaliser(null, resultat(p, e, 120, false));

        HistoriquePoint h = uneLigne();
        assertEquals(TypeActionPoints.SAISIE, h.getTypeAction());
        assertNull(h.getPointsAvant());
        assertEquals(120.0, h.getPointsApres(), 1e-9);
        assertEquals("Jean Dupont", h.getPiloteNom());
        assertEquals("LIC-1", h.getPiloteLicence());
        assertEquals("Précision", h.getEpreuveNom());
        assertEquals("Pompier-H", h.getCategorie());
        assertNotNull(h.getUuid());
        assertNotNull(h.getDateAction());
    }

    @Test
    @DisplayName("Aucun changement (mêmes points, même statut) : rien n'est journalisé")
    void aucunChangement_rienEnregistre() throws SQLException {
        Pilote p = nouveauPilote("LIC-1", "Dupont");
        Epreuve e = nouvelleEpreuve("Précision");

        dao.journaliser(resultat(p, e, 50, false), resultat(p, e, 50, false));

        assertTrue(dao.listerTous().isEmpty());
    }

    @Test
    @DisplayName("Points différents : une ligne MODIFICATION avec avant et après")
    void pointsDifferents_modification() throws SQLException {
        Pilote p = nouveauPilote("LIC-1", "Dupont");
        Epreuve e = nouvelleEpreuve("Précision");

        dao.journaliser(resultat(p, e, 10, false), resultat(p, e, 15, false));

        HistoriquePoint h = uneLigne();
        assertEquals(TypeActionPoints.MODIFICATION, h.getTypeAction());
        assertEquals(10.0, h.getPointsAvant(), 1e-9);
        assertEquals(15.0, h.getPointsApres(), 1e-9);
        assertEquals(5.0, h.getEcart(), 1e-9);
    }

    @Test
    @DisplayName("Passage à disqualifié : type DISQUALIFICATION")
    void disqualification() throws SQLException {
        Pilote p = nouveauPilote("LIC-1", "Dupont");
        Epreuve e = nouvelleEpreuve("Précision");

        dao.journaliser(resultat(p, e, 80, false), resultat(p, e, 0, true));

        assertEquals(TypeActionPoints.DISQUALIFICATION, uneLigne().getTypeAction());
    }

    @Test
    @DisplayName("Disqualification sans changement de points : journalisée quand même")
    void disqualificationSansChangementDePoints() throws SQLException {
        Pilote p = nouveauPilote("LIC-1", "Dupont");
        Epreuve e = nouvelleEpreuve("Précision");

        dao.journaliser(resultat(p, e, 0, false), resultat(p, e, 0, true));

        assertEquals(TypeActionPoints.DISQUALIFICATION, uneLigne().getTypeAction());
    }

    @Test
    @DisplayName("Première saisie directement disqualifiée : DISQUALIFICATION et non SAISIE")
    void premiereSaisieDisqualifiee() throws SQLException {
        Pilote p = nouveauPilote("LIC-1", "Dupont");
        Epreuve e = nouvelleEpreuve("Précision");

        dao.journaliser(null, resultat(p, e, 0, true));

        assertEquals(TypeActionPoints.DISQUALIFICATION, uneLigne().getTypeAction());
    }

    @Test
    @DisplayName("Déjà disqualifié, points modifiés : MODIFICATION")
    void dejaDisqualifie_modification() throws SQLException {
        Pilote p = nouveauPilote("LIC-1", "Dupont");
        Epreuve e = nouvelleEpreuve("Précision");

        dao.journaliser(resultat(p, e, 0, true), resultat(p, e, 5, true));

        assertEquals(TypeActionPoints.MODIFICATION, uneLigne().getTypeAction());
    }

    @Test
    @DisplayName("Type d'action imposé par l'appelant (RECALCUL_BAREME) conservé, même avec une disqualification")
    void typeImposeConserve() throws SQLException {
        Pilote p = nouveauPilote("LIC-1", "Dupont");
        Epreuve e = nouvelleEpreuve("Précision");
        Resultat apres = resultat(p, e, 0, true);
        apres.setTypeActionHistorique(TypeActionPoints.RECALCUL_BAREME);

        dao.journaliser(resultat(p, e, 40, false), apres);

        assertEquals(TypeActionPoints.RECALCUL_BAREME, uneLigne().getTypeAction());
    }

    // ---------- journaliser : champs recopiés ----------

    @Test
    @DisplayName("Motif : espaces retirés, vide => null, tronqué à 500 caractères")
    void motif() throws SQLException {
        Pilote p = nouveauPilote("LIC-1", "Dupont");
        Epreuve e = nouvelleEpreuve("Précision");

        Resultat r1 = resultat(p, e, 1, false);
        r1.setMotifHistorique("  Descente dangereuse  ");
        dao.journaliser(null, r1);
        Resultat r2 = resultat(p, e, 2, false);
        r2.setMotifHistorique("   ");
        dao.journaliser(null, r2);
        Resultat r3 = resultat(p, e, 3, false);
        r3.setMotifHistorique("x".repeat(800));
        dao.journaliser(null, r3);

        List<HistoriquePoint> lignes = dao.listerTous(); // du plus récent au plus ancien
        assertEquals(500, lignes.get(0).getMotif().length());
        assertNull(lignes.get(1).getMotif());
        assertEquals("Descente dangereuse", lignes.get(2).getMotif());
    }

    @Test
    @DisplayName("Valeurs saisies enregistrées en JSON")
    void valeursJson() throws SQLException {
        Pilote p = nouveauPilote("LIC-1", "Dupont");
        Epreuve e = nouvelleEpreuve("Précision");
        Resultat r = resultat(p, e, 90, false);
        r.setValeurs(Map.of("temps", 812.0));

        dao.journaliser(null, r);

        JSONObject json = new JSONObject(uneLigne().getValeursJson());
        assertEquals(812.0, json.getDouble("temps"), 1e-9);
    }

    @Test
    @DisplayName("Sans utilisateur connecté : l'auteur est le champ « saisi par » du résultat, sans rôle")
    void auteurParDefaut() throws SQLException {
        Pilote p = nouveauPilote("LIC-1", "Dupont");
        Epreuve e = nouvelleEpreuve("Précision");

        dao.journaliser(null, resultat(p, e, 10, false));

        HistoriquePoint h = uneLigne();
        assertEquals("saisie.defaut", h.getAuteur());
        assertNull(h.getAuteurRole());
    }

    @Test
    @DisplayName("Utilisateur connecté : son identifiant et son rôle sont enregistrés")
    void auteurConnecte() throws SQLException {
        SessionManager.connecter(new Utilisateur("benevole1", "hash", Role.BENEVOLE));
        Pilote p = nouveauPilote("LIC-1", "Dupont");
        Epreuve e = nouvelleEpreuve("Précision");

        dao.journaliser(null, resultat(p, e, 10, false));

        HistoriquePoint h = uneLigne();
        assertEquals("benevole1", h.getAuteur());
        assertEquals("BENEVOLE", h.getAuteurRole());
    }

    @Test
    @DisplayName("Pilote et épreuve introuvables : la ligne est quand même créée, noms à null")
    void piloteEtEpreuveInconnus() throws SQLException {
        Resultat r = new Resultat();
        r.setPiloteId(9999);
        r.setEpreuveId(9999);
        r.setPoints(5);

        dao.journaliser(null, r);

        HistoriquePoint h = uneLigne();
        assertNull(h.getPiloteNom());
        assertNull(h.getEpreuveNom());
        assertNull(h.getCategorie());
    }

    @Test
    @DisplayName("L'historique survit à la suppression du pilote (pas de clé étrangère)")
    void survitALaSuppressionDuPilote() throws SQLException {
        Pilote p = nouveauPilote("LIC-1", "Dupont");
        Epreuve e = nouvelleEpreuve("Précision");
        dao.journaliser(null, resultat(p, e, 10, false));

        new PiloteDAO().supprimer(p.getId());

        assertEquals("Jean Dupont", uneLigne().getPiloteNom());
    }

    // ---------- journaliserSuppression ----------

    @Test
    @DisplayName("Suppression : type SUPPRESSION, points avant = points du résultat, points après = 0")
    void suppression() throws SQLException {
        Pilote p = nouveauPilote("LIC-1", "Dupont");
        Epreuve e = nouvelleEpreuve("Précision");

        dao.journaliserSuppression(resultat(p, e, 75, false));

        HistoriquePoint h = uneLigne();
        assertEquals(TypeActionPoints.SUPPRESSION, h.getTypeAction());
        assertEquals(75.0, h.getPointsAvant(), 1e-9);
        assertEquals(0.0, h.getPointsApres(), 1e-9);
        assertNull(h.getValeursJson());
    }

    // ---------- listerTous ----------

    @Test
    @DisplayName("listerTous : vide au départ")
    void listerTous_vide() throws SQLException {
        assertTrue(dao.listerTous().isEmpty());
    }

    @Test
    @DisplayName("listerTous : du plus récent au plus ancien")
    void listerTous_ordre() throws SQLException {
        Pilote p = nouveauPilote("LIC-1", "Dupont");
        Epreuve e = nouvelleEpreuve("Précision");
        for (int points = 1; points <= 3; points++) {
            dao.journaliser(null, resultat(p, e, points, false));
        }

        List<HistoriquePoint> lignes = dao.listerTous();

        assertEquals(3, lignes.size());
        assertEquals(3.0, lignes.get(0).getPointsApres(), 1e-9);
        assertEquals(2.0, lignes.get(1).getPointsApres(), 1e-9);
        assertEquals(1.0, lignes.get(2).getPointsApres(), 1e-9);
    }

    // ---------- construireCategorie ----------

    @Test
    @DisplayName("construireCategorie : catégorie + initiale du genre")
    void construireCategorie() {
        assertEquals("Pompier-H", HistoriqueDAO.construireCategorie("POMPIER", "Homme"));
        assertEquals("Open-F", HistoriqueDAO.construireCategorie("OPEN", "femme"));
        assertEquals("Open-H", HistoriqueDAO.construireCategorie("OPEN", " h "));
    }

    @Test
    @DisplayName("construireCategorie : sans genre, seule la catégorie ; code inconnu => Pompier")
    void construireCategorie_sansGenre() {
        assertEquals("Pompier", HistoriqueDAO.construireCategorie(null, null));
        assertEquals("Open", HistoriqueDAO.construireCategorie("OPEN", "   "));
        assertEquals("Pompier", HistoriqueDAO.construireCategorie("inconnu", ""));
    }
}