package com.pps.parapente.service;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pps.parapente.dao.UtilisateurDAO.CompteLocal;
import com.pps.parapente.model.Role;
import com.pps.parapente.sync.CompteDistant;
import com.pps.parapente.sync.SourceComptesDistants;

@DisplayName("VerificationComptesService — comptes locaux comparés à la base en ligne")
class VerificationComptesServiceTest {

    private static final Instant T0 = Instant.parse("2026-01-01T10:00:00Z");
    private static final Instant T1 = Instant.parse("2026-01-02T10:00:00Z");

    private FauxUtilisateurDAO dao;
    private FausseSource enLigne;
    private List<String> etapes;

    @BeforeEach
    void preparer() {
        dao = new FauxUtilisateurDAO().avecExistant("invité");
        enLigne = new FausseSource();
        etapes = new ArrayList<>();
    }

    /** Service dont la connexion est une base H2 mémoire jetable (pour la transaction de mise à jour). */
    private VerificationComptesService service(boolean configure) {
        return new VerificationComptesService(dao,
                () -> configure ? Optional.<SourceComptesDistants>of(enLigne) : Optional.empty()) {
            @Override
            Connection connexion() throws SQLException {
                return DriverManager.getConnection("jdbc:h2:mem:verif" + System.nanoTime());
            }
        };
    }

    private CompteDistant distant(String id, String role, Instant maj) {
        return new CompteDistant(id, "h", role, true, maj);
    }

    // ---------- comparer ----------

    @Test
    @DisplayName("VC-U01 : compte absent en ligne → à supprimer ; admin et invité protégés")
    void comparer_suppression() {
        var plan = VerificationComptesService.comparer(
                List.of(new CompteLocal(1, "marie", T0), new CompteLocal(2, "admin", T0), new CompteLocal(3, "Invité", T0)),
                List.of(distant("autre", "PILOTE", T0)));

        assertEquals(1, plan.aSupprimer.size());
        assertEquals("marie", plan.aSupprimer.get(0).getIdentifiant());
        assertTrue(plan.aMettreAJour.isEmpty());
    }

    @Test
    @DisplayName("VC-U02 : compte à créer (non encore envoyé) jamais supprimé")
    void comparer_a_creer() {
        var plan = VerificationComptesService.comparer(
                List.of(new CompteLocal(1, "nouveau", null, true)), List.of(distant("autre", "PILOTE", T0)));
        assertTrue(plan.aSupprimer.isEmpty());
    }

    @Test
    @DisplayName("VC-U03 : version en ligne plus récente → mise à jour ; plus ancienne ou égale → rien")
    void comparer_mise_a_jour() {
        var plan = VerificationComptesService.comparer(
                List.of(new CompteLocal(1, "a", T0), new CompteLocal(2, "b", T1), new CompteLocal(3, "c", T1)),
                List.of(distant("A", "BENEVOLE", T1), distant("b", "PILOTE", T0), distant("c", "PILOTE", T1)));

        assertEquals(1, plan.aMettreAJour.size());
        assertEquals("a", plan.aMettreAJour.keySet().iterator().next().getIdentifiant());
    }

    @Test
    @DisplayName("VC-U04 : date locale inconnue → l'en-ligne gagne ; date en ligne inconnue → rien")
    void comparer_dates_nulles() {
        var plan = VerificationComptesService.comparer(
                List.of(new CompteLocal(1, "a", null), new CompteLocal(2, "b", T0)),
                List.of(distant("a", "PILOTE", T1), distant("b", "PILOTE", null)));
        assertEquals(1, plan.aMettreAJour.size());
    }

    @Test
    @DisplayName("VC-U05 : rôle inconnu en ligne → compte non mis à jour")
    void comparer_role_inconnu() {
        var plan = VerificationComptesService.comparer(
                List.of(new CompteLocal(1, "a", T0)), List.of(distant("a", "SUPER_ROI", T1)));
        assertTrue(plan.aMettreAJour.isEmpty());
    }

    @Test
    @DisplayName("VC-U06 : roleConnu et cle")
    void utilitaires() {
        assertEquals(Role.PILOTE, VerificationComptesService.roleConnu(" PILOTE "));
        assertNull(VerificationComptesService.roleConnu(null));
        assertNull(VerificationComptesService.roleConnu("n'importe quoi"));
        assertEquals("marie", VerificationComptesService.cle("  MaRie "));
        assertEquals("", VerificationComptesService.cle(null));
    }

    // ---------- verifier ----------

    @Test
    @DisplayName("VC-U07 : compte invité recréé s'il manque")
    void invite_recree() throws Exception {
        dao.existants.clear();
        service(false).verifier(etapes::add);
        assertEquals(List.of("invité"), dao.creesEnLigne);
    }

    @Test
    @DisplayName("VC-U08 : non configuré → NON_CONFIGURE")
    void non_configure() throws Exception {
        var r = service(false).verifier(etapes::add);
        assertEquals(VerificationComptesService.Etat.NON_CONFIGURE, r.getEtat());
        assertFalse(r.getMessage().isBlank());
    }

    @Test
    @DisplayName("VC-U09 : réseau en panne → HORS_LIGNE, aucun compte supprimé")
    void hors_ligne() throws Exception {
        enLigne.panne = new java.net.ConnectException("refusé");
        dao.aVerifier = List.of(new CompteLocal(1, "marie", T0));

        var r = service(true).verifier(etapes::add);

        assertEquals(VerificationComptesService.Etat.HORS_LIGNE, r.getEtat());
        assertTrue(dao.supprimes.isEmpty());
    }

    @Test
    @DisplayName("VC-U10 : table en ligne vide → BASE_EN_LIGNE_VIDE, rien n'est supprimé")
    void base_vide() throws Exception {
        dao.aVerifier = List.of(new CompteLocal(1, "marie", T0));

        var r = service(true).verifier(etapes::add);

        assertEquals(VerificationComptesService.Etat.BASE_EN_LIGNE_VIDE, r.getEtat());
        assertTrue(dao.supprimes.isEmpty());
    }

    @Test
    @DisplayName("VC-U11 : comptes à jour → A_JOUR sans modification")
    void a_jour() throws Exception {
        enLigne.avec("marie");
        dao.aVerifier = List.of(new CompteLocal(1, "marie", T1));
        enLigne.comptes.clear();
        enLigne.comptes.add(distant("marie", "PILOTE", T0));

        var r = service(true).verifier(etapes::add);

        assertEquals(VerificationComptesService.Etat.A_JOUR, r.getEtat());
        assertTrue(dao.supprimes.isEmpty());
        assertTrue(dao.misAJour.isEmpty());
    }

    @Test
    @DisplayName("VC-U12 : compte supprimé en ligne → supprimé en local ; compte modifié → mis à jour")
    void application_du_plan() throws Exception {
        enLigne.comptes.add(distant("modifie", "BENEVOLE", T1));
        dao.aVerifier = List.of(new CompteLocal(1, "supprime", T0), new CompteLocal(2, "modifie", T0));

        var r = service(true).verifier(etapes::add);

        assertEquals(VerificationComptesService.Etat.A_JOUR, r.getEtat());
        assertEquals(List.of(1), dao.supprimes);
        assertEquals(List.of(2), dao.misAJour);
        assertTrue(etapes.contains("Mise à jour des comptes de cet ordinateur…"));
    }

    @Test
    @DisplayName("VC-U13 : les étapes de progression sont annoncées dans l'ordre")
    void etapes_annoncees() throws Exception {
        enLigne.avec("marie");
        dao.aVerifier = List.of(new CompteLocal(1, "marie", T1));
        service(true).verifier(etapes::add);
        assertEquals("Vérification du compte invité…", etapes.get(0));
        assertEquals("Connexion à la base en ligne…", etapes.get(1));
        assertEquals("Comparaison des comptes avec la base en ligne…", etapes.get(2));
    }
}

