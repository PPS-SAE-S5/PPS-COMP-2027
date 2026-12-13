package com.pps.parapente.sync;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;

import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("CompteDistant — lecture d'un compte renvoyé par Supabase")
class CompteDistantTest {

    @Test
    @DisplayName("CDT-U01 : ligne complète lue correctement")
    void ligne_complete() {
        CompteDistant c = CompteDistant.depuisJson(new JSONObject()
                .put("identifiant", " marie ").put("mot_de_passe", "h").put("role", "PILOTE")
                .put("actif", false).put("updated_at", "2026-05-01T12:00:00+02:00"));
        assertEquals("marie", c.getIdentifiant());
        assertEquals("h", c.getMotDePasseHache());
        assertEquals("PILOTE", c.getRole());
        assertFalse(c.isActif());
        assertEquals(Instant.parse("2026-05-01T10:00:00Z"), c.getMajLe());
    }

    @Test
    @DisplayName("CDT-U02 : identifiant vide ou absent → null")
    void sans_identifiant() {
        assertNull(CompteDistant.depuisJson(new JSONObject().put("role", "PILOTE")));
        assertNull(CompteDistant.depuisJson(new JSONObject().put("identifiant", "   ")));
    }

    @Test
    @DisplayName("CDT-U03 : valeurs par défaut — actif vrai, date nulle")
    void defauts() {
        CompteDistant c = CompteDistant.depuisJson(new JSONObject().put("identifiant", "x"));
        assertTrue(c.isActif());
        assertNull(c.getMajLe());
        assertEquals("", c.getRole());
    }

    @Test
    @DisplayName("CDT-U04 : lireDate — formats acceptés et valeurs invalides")
    void lire_date() {
        assertEquals(Instant.parse("2026-05-01T10:00:00Z"), CompteDistant.lireDate("2026-05-01T10:00:00Z"));
        assertEquals(Instant.parse("2026-05-01T10:00:00Z"), CompteDistant.lireDate("2026-05-01T10:00:00+00:00"));
        assertNull(CompteDistant.lireDate(null));
        assertNull(CompteDistant.lireDate(""));
        assertNull(CompteDistant.lireDate("null"));
        assertNull(CompteDistant.lireDate("hier"));
    }
}
