package com.pps.parapente.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ImportPilotesServiceTest {

    @Test
    void litLAnneeSousPlusieursFormes() {
        assertEquals(1990, ImportPilotesService.lireAnnee("1990"));
        assertEquals(1990, ImportPilotesService.lireAnnee("12/03/1990"));
        assertEquals(1990, ImportPilotesService.lireAnnee("1990-03-12"));
        assertEquals(1990, ImportPilotesService.lireAnnee("32944"));
        assertThrows(IllegalArgumentException.class, () -> ImportPilotesService.lireAnnee("trente"));
    }

    @Test
    void refuseUnFichierSansLesColonnesObligatoires() {
        assertThrows(IllegalArgumentException.class,
                () -> new ImportPilotesService().importer(List.of(List.of("Nom", "Prénom"))));
    }
}
