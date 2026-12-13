package com.pps.parapente.dao;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

import com.pps.parapente.util.DossierDonnees;

class DatabaseManagerTest {

    @Test
    void dossierDeDonneesEstAbsoluEtNEstPlusData() {
        // getDataDirectory() a été supprimé donc DatabaseManager utilise directement DossierDonnees
        Path dossier = DossierDonnees.racine();

        assertTrue(dossier.isAbsolute());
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
