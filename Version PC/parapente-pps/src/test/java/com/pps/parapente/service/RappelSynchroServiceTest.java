package com.pps.parapente.service;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.SQLException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pps.parapente.service.RappelSynchroService.Etat;
import com.pps.parapente.sync.RapportSync;
import com.pps.parapente.sync.SyncConfig;

@DisplayName("RappelSynchroService — bandeau et bouton de synchronisation (scores / comptes)")
class RappelSynchroServiceTest {

    private static SyncConfig configure() {
        SyncConfig c = new SyncConfig();
        c.setUrl("http://localhost");
        c.setCleAnon("cle");
        return c;
    }

    private static RappelSynchroService scores(int[] restants, RapportSync rapport) {
        return new RappelSynchroService(RappelSynchroService.SCORES, () -> restants[0],
                RappelSynchroServiceTest::configure, c -> rapport);
    }

    @Test
    @DisplayName("RS-U01 : textes des boutons")
    void boutons() {
        assertEquals("Synchroniser les scores", scores(new int[]{0}, null).getTexteBouton());
        var comptes = new RappelSynchroService(RappelSynchroService.COMPTES, () -> 0, SyncConfig::new, c -> null);
        assertEquals("Envoyer les comptes", comptes.getTexteBouton());
    }

    @Test
    @DisplayName("RS-U02 : etat — rien à envoyer → A_JOUR")
    void etat_a_jour() throws Exception {
        var b = scores(new int[]{0}, null).etat();
        assertEquals(Etat.A_JOUR, b.getEtat());
        assertTrue(b.isConfigure());
        assertTrue(b.getMessage().contains("Tous les scores"));
    }

    @Test
    @DisplayName("RS-U03 : etat — singulier / pluriel")
    void etat_a_envoyer() throws Exception {
        assertTrue(scores(new int[]{1}, null).etat().getMessage().startsWith("1 score n'a pas encore été envoyé"));
        assertTrue(scores(new int[]{4}, null).etat().getMessage().startsWith("4 scores n'ont pas encore été envoyés"));
    }

    @Test
    @DisplayName("RS-U04 : etat — non configuré → le bandeau le précise")
    void etat_non_configure() throws Exception {
        var s = new RappelSynchroService(RappelSynchroService.SCORES, () -> 2, SyncConfig::new, c -> null);
        var b = s.etat();
        assertEquals(Etat.A_ENVOYER, b.getEtat());
        assertFalse(b.isConfigure());
        assertTrue(b.getMessage().contains("non configurée"));
    }

    @Test
    @DisplayName("RS-U05 : etat — erreur de base locale propagée")
    void etat_erreur_base() {
        var s = new RappelSynchroService(RappelSynchroService.SCORES, () -> { throw new SQLException("x"); },
                RappelSynchroServiceTest::configure, c -> null);
        assertThrows(SQLException.class, s::etat);
    }

    @Test
    @DisplayName("RS-U06 : synchroniser — non configuré → échec sans appel")
    void synchro_non_configure() {
        var s = new RappelSynchroService(RappelSynchroService.SCORES, () -> 1, SyncConfig::new,
                c -> { throw new AssertionError(); });
        var r = s.synchroniser();
        assertFalse(r.isReussi());
        assertTrue(r.getMessage().contains("pas configurées"));
    }

    @Test
    @DisplayName("RS-U07 : synchroniser — succès, plus rien en attente")
    void synchro_ok() {
        var rapport = new RapportSync();
        rapport.resultatsRecus = 2;
        rapport.resultatsEnvoyes = 3;
        var r = scores(new int[]{0}, rapport).synchroniser();
        assertTrue(r.isReussi());
        assertTrue(r.getMessage().contains("2 reçus, 3 envoyés."));
    }

    @Test
    @DisplayName("RS-U08 : synchroniser — il reste des scores → échec avec la cause")
    void synchro_restants() {
        var r = scores(new int[]{2}, new RapportSync()).synchroniser();
        assertFalse(r.isReussi());
        assertTrue(r.getMessage().contains("2 scores n'ont pas pu être envoyés"));
        assertTrue(r.getMessage().contains("pas encore dans la base en ligne"));
    }

    @Test
    @DisplayName("RS-U09 : synchroniser — comptes en conflit → échec avec le message de conflit")
    void synchro_conflit() {
        var rapport = new RapportSync();
        rapport.comptesEnConflit.add("marie");
        var s = new RappelSynchroService(RappelSynchroService.COMPTES, () -> 0,
                RappelSynchroServiceTest::configure, c -> rapport);
        var r = s.synchroniser();
        assertFalse(r.isReussi());
        assertTrue(r.getMessage().contains("« marie » existe déjà en ligne"));
    }

    @Test
    @DisplayName("RS-U10 : synchroniser — avertissement du rapport ajouté au bilan")
    void synchro_avertissement() {
        var rapport = new RapportSync();
        rapport.ajouterAvertissement("attention");
        var r = scores(new int[]{0}, rapport).synchroniser();
        assertTrue(r.isReussi());
        assertTrue(r.getMessage().contains("attention"));
    }

    @Test
    @DisplayName("RS-U11 : synchroniser — exception réseau → échec, données conservées")
    void synchro_exception() {
        var s = new RappelSynchroService(RappelSynchroService.SCORES, () -> 1, RappelSynchroServiceTest::configure,
                c -> { throw new java.net.ConnectException("refusé"); });
        var r = s.synchroniser();
        assertFalse(r.isReussi());
        assertTrue(r.getMessage().contains("restent enregistrés sur cet ordinateur"));
    }

    @Test
    @DisplayName("RS-U12 : bilan des comptes — pas de « reçus »")
    void bilan_comptes() {
        var rapport = new RapportSync();
        rapport.utilisateursEnvoyes = 1;
        var s = new RappelSynchroService(RappelSynchroService.COMPTES, () -> 0, RappelSynchroServiceTest::configure, c -> rapport);
        String b = s.bilan(rapport);
        assertTrue(b.startsWith("Comptes envoyés ("));
        assertTrue(b.endsWith("1 envoyé."));
        assertFalse(b.contains("reçu"));
    }
}
