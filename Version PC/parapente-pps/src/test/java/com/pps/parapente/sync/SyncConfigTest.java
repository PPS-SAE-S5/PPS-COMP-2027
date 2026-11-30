package com.pps.parapente.sync;

import com.pps.parapente.util.DossierDonnees;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SyncConfig lit et écrit sync.properties dans le dossier de données (DossierDonnees).
 * Avec Maven, ce dossier est target/donnees-test (propriété pps.dossier.donnees du pom.xml).
 * Le test sauvegarde quand même le fichier existant avant chaque cas et le remet en place ensuite :
 * lancé hors Maven, la vraie configuration n'est jamais perdue.
 */
class SyncConfigTest {

    private static final Path FICHIER = DossierDonnees.fichier("sync.properties");

    private byte[] sauvegarde;

    @BeforeEach
    void sauvegarderLeFichierExistant() throws IOException {
        sauvegarde = Files.exists(FICHIER) ? Files.readAllBytes(FICHIER) : null;
        Files.deleteIfExists(FICHIER);
    }

    @AfterEach
    void restaurerLeFichier() throws IOException {
        if (sauvegarde != null) {
            Files.createDirectories(FICHIER.getParent());
            Files.write(FICHIER, sauvegarde);
        } else {
            Files.deleteIfExists(FICHIER);
        }
    }

    @Test
    @DisplayName("charger sans fichier : configuration vide, non configurée, sync auto désactivée")
    void chargerSansFichier() {
        SyncConfig c = SyncConfig.charger();

        assertEquals("", c.getUrl());
        assertEquals("", c.getCleAnon());
        assertEquals("", c.getDerniereSync());
        assertFalse(c.isSyncAuto());
        assertFalse(c.estConfigure());
    }

    @Test
    @DisplayName("sauvegarder puis charger : toutes les valeurs reviennent")
    void aller_retour() {
        SyncConfig c = new SyncConfig();
        c.setUrl("https://exemple.supabase.co");
        c.setCleAnon("cle-de-test");
        c.setSyncAuto(true);
        c.setDerniereSync("04/11/2026 10:01");

        c.sauvegarder();
        SyncConfig relue = SyncConfig.charger();

        assertEquals("https://exemple.supabase.co", relue.getUrl());
        assertEquals("cle-de-test", relue.getCleAnon());
        assertTrue(relue.isSyncAuto());
        assertEquals("04/11/2026 10:01", relue.getDerniereSync());
        assertTrue(relue.estConfigure());
    }

    @Test
    @DisplayName("sauvegarder : espaces autour de l'URL et de la clé retirés")
    void sauvegarder_trim() {
        SyncConfig c = new SyncConfig();
        c.setUrl("  https://exemple.supabase.co  ");
        c.setCleAnon("  cle  ");

        c.sauvegarder();
        SyncConfig relue = SyncConfig.charger();

        assertEquals("https://exemple.supabase.co", relue.getUrl());
        assertEquals("cle", relue.getCleAnon());
    }

    @Test
    @DisplayName("sauvegarder : URL ou clé null enregistrées comme chaînes vides")
    void sauvegarder_null() {
        SyncConfig c = new SyncConfig();
        c.setUrl(null);
        c.setCleAnon(null);
        c.setDerniereSync(null);

        c.sauvegarder();
        SyncConfig relue = SyncConfig.charger();

        assertEquals("", relue.getUrl());
        assertEquals("", relue.getCleAnon());
        assertEquals("", relue.getDerniereSync());
    }

    @Test
    @DisplayName("charger : fichier sans aucune clé => valeurs par défaut")
    void chargerFichierVide() throws IOException {
        Files.createDirectories(FICHIER.getParent());
        Files.writeString(FICHIER, "# rien d'utile\n");

        SyncConfig c = SyncConfig.charger();

        assertFalse(c.estConfigure());
        assertFalse(c.isSyncAuto());
    }

    @Test
    @DisplayName("estConfigure : il faut l'URL ET la clé, non blanches")
    void estConfigure() {
        SyncConfig c = new SyncConfig();
        assertFalse(c.estConfigure());

        c.setUrl("https://exemple.supabase.co");
        assertFalse(c.estConfigure());

        c.setCleAnon("   ");
        assertFalse(c.estConfigure());

        c.setCleAnon("cle");
        assertTrue(c.estConfigure());

        c.setUrl(" ");
        assertFalse(c.estConfigure());
    }

    @Test
    @DisplayName("FORMAT_DATE : jj/MM/aaaa HH:mm")
    void formatDate() {
        assertEquals("04/11/2026 10:01", SyncConfig.FORMAT_DATE.format(LocalDateTime.of(2026, 11, 4, 10, 1)));
    }
}