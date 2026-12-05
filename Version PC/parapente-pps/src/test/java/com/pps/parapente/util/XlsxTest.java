package com.pps.parapente.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class XlsxTest {

    @TempDir Path dossier;

    @Test
    void relitCeQuiAEteEcrit() throws IOException {
        Path f = dossier.resolve("a.xlsx");
        Xlsx.ecrire(f, List.of(new Xlsx.Feuille("Épreuve : 1/2", List.of(
                List.of("Nom", "Points"),
                Arrays.asList("=1+1 <é&>", 12.0),
                Arrays.asList(null, 3)))));
        assertEquals(List.of(
                List.of("Nom", "Points"),
                List.of("=1+1 <é&>", "12"),
                List.of("", "3")), Xlsx.lire(f));
    }

    @Test
    void refuseUnFichierQuiNEstPasUnClasseur() throws IOException {
        Path f = Files.writeString(dossier.resolve("b.xlsx"), "nom;prenom");
        assertThrows(IOException.class, () -> Xlsx.lire(f));
    }
}
