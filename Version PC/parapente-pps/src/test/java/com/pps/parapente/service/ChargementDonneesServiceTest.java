package com.pps.parapente.service;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pps.parapente.sync.RapportSync;
import com.pps.parapente.sync.SyncConfig;

@DisplayName("ChargementDonneesService — chargement des données en ligne à la connexion")
class ChargementDonneesServiceTest {

    private static SyncConfig configure() {
        SyncConfig c = new SyncConfig();
        c.setUrl("http://localhost");
        c.setCleAnon("cle");
        return c;
    }

    @Test
    @DisplayName("CD-U01 : non configuré → NON_CONFIGURE, aucun appel réseau")
    void non_configure() {
        var appels = new AtomicInteger();
        var r = new ChargementDonneesService(SyncConfig::new, c -> { appels.incrementAndGet(); return new RapportSync(); }).charger();
        assertEquals(ChargementDonneesService.Etat.NON_CONFIGURE, r.getEtat());
        assertEquals("", r.getMessage());
        assertEquals(0, appels.get());
    }

    @Test
    @DisplayName("CD-U02 : configuration nulle → NON_CONFIGURE")
    void configuration_nulle() {
        var r = new ChargementDonneesService(() -> null, c -> new RapportSync()).charger();
        assertEquals(ChargementDonneesService.Etat.NON_CONFIGURE, r.getEtat());
    }

    @Test
    @DisplayName("CD-U03 : configuration illisible → ECHEC avec message")
    void configuration_illisible() {
        var r = new ChargementDonneesService(() -> { throw new IllegalStateException("corrompue"); },
                c -> new RapportSync()).charger();
        assertEquals(ChargementDonneesService.Etat.ECHEC, r.getEtat());
        assertTrue(r.getMessage().contains("n'ont pas pu être récupérées"));
    }

    @Test
    @DisplayName("CD-U04 : réseau en panne → ECHEC, message sans point doublé")
    void echec_reseau() {
        var r = new ChargementDonneesService(ChargementDonneesServiceTest::configure,
                c -> { throw new java.net.ConnectException("refusé"); }).charger();
        assertEquals(ChargementDonneesService.Etat.ECHEC, r.getEtat());
        assertTrue(r.getMessage().contains("Vous travaillez avec les données de cet ordinateur"));
        assertFalse(r.getMessage().contains(".)"));
    }

    @Test
    @DisplayName("CD-U05 : réception réussie → CHARGE (la configuration reçue est celle fournie)")
    void charge() {
        var recue = new java.util.concurrent.atomic.AtomicReference<SyncConfig>();
        var r = new ChargementDonneesService(ChargementDonneesServiceTest::configure,
                c -> { recue.set(c); return new RapportSync(); }).charger();
        assertEquals(ChargementDonneesService.Etat.CHARGE, r.getEtat());
        assertNotNull(recue.get());
        assertEquals("http://localhost", recue.get().getUrl());
    }

    @Test
    @DisplayName("CD-U06 : raison retire les points finaux")
    void raison() {
        assertFalse(ChargementDonneesService.raison(new RuntimeException("problème...")).endsWith("."));
    }
}
