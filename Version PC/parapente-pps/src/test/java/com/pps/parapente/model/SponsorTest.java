package com.pps.parapente.model;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Sponsor — modèle")
class SponsorTest {

    @Test
    @DisplayName("SPM-U01 : espaces retirés, null devient vide")
    void normalisation() {
        Sponsor s = new Sponsor("  Acme ", " a.png ");
        assertEquals("Acme", s.getNom());
        assertEquals("a.png", s.getLogo());
        assertTrue(s.aUnLogo());
        Sponsor v = new Sponsor(null, null);
        assertEquals("", v.getNom());
        assertFalse(v.aUnLogo());
    }

    @Test
    @DisplayName("SPM-U02 : toString renvoie le nom")
    void to_string() {
        assertEquals("Acme", new Sponsor("Acme", "").toString());
    }
}
