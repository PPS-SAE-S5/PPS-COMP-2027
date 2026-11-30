package com.pps.parapente.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ResultatTest {

    @Test
    @DisplayName("Valeurs par défaut : liste de valeurs vide (jamais null), pas d'état « avant » fourni")
    void valeursParDefaut() {
        Resultat r = new Resultat();

        assertNotNull(r.getValeurs());
        assertTrue(r.getValeurs().isEmpty());
        assertFalse(r.isEtatAvantFourni());
        assertFalse(r.isSansHistorique());
        assertNull(r.getEtatAvant());
        assertFalse(r.isDisqualifie());
    }

    @Test
    @DisplayName("setEtatAvant(null) : l'état est marqué comme fourni (le pilote n'avait pas de résultat)")
    void etatAvantNull() {
        Resultat r = new Resultat();

        r.setEtatAvant(null);

        assertTrue(r.isEtatAvantFourni());
        assertNull(r.getEtatAvant());
    }

    @Test
    @DisplayName("setEtatAvant(x) : l'état précédent est conservé")
    void etatAvantRenseigne() {
        Resultat r = new Resultat();
        Resultat avant = new Resultat();
        avant.setPoints(42);

        r.setEtatAvant(avant);

        assertTrue(r.isEtatAvantFourni());
        assertSame(avant, r.getEtatAvant());
    }
}