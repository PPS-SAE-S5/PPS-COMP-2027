package com.pps.parapente.dao;

import com.pps.parapente.util.DossierDonnees;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

class DatabaseManagerTest {

    @Test
    void dossierDeDonneesEstLeDossierDeDossierDonnees() {
        Path dossier = DatabaseManager.getDataDirectory();

        assertTrue(dossier.isAbsolute());
        assertEquals(DossierDonnees.racine(), dossier);
        assertFalse(dossier.getFileName().toString().equals("data"));
    }

    @Test
    void urlDeLaBasePointeDansLeDossierDeDonnees() {
        String url = DatabaseManager.urlBase();
        String attendu = DossierDonnees.fichier("pps_championnat").toString().replace('\\', '/');

        assertTrue(url.startsWith("jdbc:h2:file:" + attendu));
        assertFalse(url.contains("\\"));
        assertTrue(url.endsWith(";AUTO_SERVER=TRUE"));
    }
}
