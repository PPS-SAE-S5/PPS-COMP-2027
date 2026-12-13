package com.pps.parapente.service;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pps.parapente.service.EtatDonneesService.Couleur;
import com.pps.parapente.sync.SyncConfig;

@DisplayName("EtatDonneesService — voyant « données à jour / en retard / en attente »")
class EtatDonneesServiceTest {

    private static SyncConfig configure() {
        SyncConfig c = new SyncConfig();
        c.setUrl("http://localhost");
        c.setCleAnon("cle");
        return c;
    }

    private static Map<String, Integer> retard(int pilotes, int resultats) {
        Map<String, Integer> m = new LinkedHashMap<>();
        m.put("pilotes", pilotes);
        m.put("résultats", resultats);
        return m;
    }

    @Test
    @DisplayName("ED-U01 : rien à envoyer, rien en retard → VERT")
    void vert() {
        var e = new EtatDonneesService(() -> 0, () -> 0, EtatDonneesServiceTest::configure, c -> retard(0, 0)).evaluer();
        assertEquals(Couleur.VERT, e.getCouleur());
        assertEquals("Données à jour", e.getTexte());
    }

    @Test
    @DisplayName("ED-U02 : scores à envoyer → ORANGE avec le détail")
    void orange() {
        var e = new EtatDonneesService(() -> 3, () -> 1, EtatDonneesServiceTest::configure, c -> retard(0, 0)).evaluer();
        assertEquals(Couleur.ORANGE, e.getCouleur());
        assertTrue(e.getDetail().contains("3 scores et 1 compte en attente d'envoi."));
    }

    @Test
    @DisplayName("ED-U03 : modifications en ligne non reçues → ROUGE, détail par table")
    void rouge() {
        var e = new EtatDonneesService(() -> 0, () -> 0, EtatDonneesServiceTest::configure, c -> retard(2, 1)).evaluer();
        assertEquals(Couleur.ROUGE, e.getCouleur());
        assertTrue(e.getDetail().contains("3 modifications en ligne"));
        assertTrue(e.getDetail().contains("pilotes : 2"));
        assertTrue(e.getDetail().contains("résultats : 1"));
    }

    @Test
    @DisplayName("ED-U04 : une seule modification → singulier ; le retard prime sur l'attente d'envoi")
    void rouge_singulier_et_priorite() {
        var e = new EtatDonneesService(() -> 5, () -> 0, EtatDonneesServiceTest::configure, c -> retard(1, 0)).evaluer();
        assertEquals(Couleur.ROUGE, e.getCouleur());
        assertTrue(e.getDetail().startsWith("1 modification en ligne n'est pas encore"));
        assertTrue(e.getDetail().contains("5 scores en attente"));
    }

    @Test
    @DisplayName("ED-U05 : synchronisation non configurée → GRIS (ou ORANGE s'il y a des envois en attente)")
    void non_configure() {
        var gris = new EtatDonneesService(() -> 0, () -> 0, SyncConfig::new, c -> { throw new AssertionError(); }).evaluer();
        assertEquals(Couleur.GRIS, gris.getCouleur());
        var orange = new EtatDonneesService(() -> 1, () -> 0, SyncConfig::new, c -> { throw new AssertionError(); }).evaluer();
        assertEquals(Couleur.ORANGE, orange.getCouleur());
    }

    @Test
    @DisplayName("ED-U06 : configuration illisible (exception) ou nulle → traitée comme non configurée")
    void configuration_en_erreur() {
        var e1 = new EtatDonneesService(() -> 0, () -> 0, () -> { throw new IllegalStateException(); }, c -> retard(0, 0)).evaluer();
        assertEquals(Couleur.GRIS, e1.getCouleur());
        var e2 = new EtatDonneesService(() -> 0, () -> 0, () -> null, c -> retard(0, 0)).evaluer();
        assertEquals(Couleur.GRIS, e2.getCouleur());
    }

    @Test
    @DisplayName("ED-U07 : base en ligne injoignable → GRIS « non vérifiées » (ORANGE si envois en attente)")
    void reseau_en_panne() {
        var gris = new EtatDonneesService(() -> 0, () -> 0, EtatDonneesServiceTest::configure,
                c -> { throw new java.net.ConnectException("refusé"); }).evaluer();
        assertEquals(Couleur.GRIS, gris.getCouleur());
        assertEquals("Données non vérifiées", gris.getTexte());

        var orange = new EtatDonneesService(() -> 0, () -> 2, EtatDonneesServiceTest::configure,
                c -> { throw new java.net.ConnectException("refusé"); }).evaluer();
        assertEquals(Couleur.ORANGE, orange.getCouleur());
    }

    @Test
    @DisplayName("ED-U08 : base locale illisible → GRIS « état inconnu »")
    void base_locale_en_erreur() {
        var e = new EtatDonneesService(() -> { throw new SQLException("disque"); }, () -> 0,
                EtatDonneesServiceTest::configure, c -> retard(0, 0)).evaluer();
        assertEquals(Couleur.GRIS, e.getCouleur());
        assertEquals("État des données inconnu", e.getTexte());
    }

    @Test
    @DisplayName("ED-U09 : enAttente — pluriels et absence")
    void en_attente() {
        assertNull(EtatDonneesService.enAttente(0, 0));
        assertEquals("1 score en attente d'envoi.", EtatDonneesService.enAttente(1, 0));
        assertEquals("2 comptes en attente d'envoi.", EtatDonneesService.enAttente(0, 2));
        assertEquals("2 scores et 1 compte en attente d'envoi.", EtatDonneesService.enAttente(2, 1));
    }
}
