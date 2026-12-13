package com.pps.parapente.sync;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("ComparaisonBase — comptage des lignes en ligne plus récentes que les lignes locales")
class ComparaisonBaseTest {

    private static final Instant T = Instant.parse("2026-05-01T10:00:00Z");

    private static Map<String, Instant> carte(Object... paires) {
        Map<String, Instant> m = new HashMap<>();
        for (int i = 0; i < paires.length; i += 2) m.put((String) paires[i], (Instant) paires[i + 1]);
        return m;
    }

    @Test
    @DisplayName("CB-U01 : bases identiques → 0")
    void identiques() {
        assertEquals(0, ComparaisonBase.compter(carte("a", T), carte("a", T)));
    }

    @Test
    @DisplayName("CB-U02 : ligne en ligne absente en local → compte 1")
    void absente_en_local() {
        assertEquals(1, ComparaisonBase.compter(carte(), carte("a", T)));
    }

    @Test
    @DisplayName("CB-U03 : ligne seulement locale → ignorée (c'est un envoi, pas un retard)")
    void seulement_locale() {
        assertEquals(0, ComparaisonBase.compter(carte("a", T), carte()));
    }

    @Test
    @DisplayName("CB-U04 : écart d'une seconde toléré, au-delà → retard")
    void tolerance() {
        assertEquals(0, ComparaisonBase.compter(carte("a", T), carte("a", T.plusSeconds(1))));
        assertEquals(1, ComparaisonBase.compter(carte("a", T), carte("a", T.plusMillis(1001))));
    }

    @Test
    @DisplayName("CB-U05 : version en ligne plus ancienne → pas de retard")
    void en_ligne_plus_ancienne() {
        assertEquals(0, ComparaisonBase.compter(carte("a", T.plusSeconds(60)), carte("a", T)));
    }

    @Test
    @DisplayName("CB-U06 : date locale inconnue → l'en-ligne datée est plus récente ; date en ligne inconnue → rien")
    void dates_nulles() {
        assertEquals(1, ComparaisonBase.compter(carte("a", null), carte("a", T)));
        assertEquals(0, ComparaisonBase.compter(carte("a", T), carte("a", null)));
    }

    @Test
    @DisplayName("CB-U07 : cle — insensible à la casse et aux espaces")
    void cle() {
        assertEquals("ab12", ComparaisonBase.cle("  AB12 "));
        assertEquals("", ComparaisonBase.cle(null));
    }

    @Test
    @DisplayName("CB-U08 : distant — clé normalisée, lignes sans clé ignorées, date lue")
    void distant() {
        JSONArray lignes = new JSONArray()
                .put(new JSONObject().put("numero_licence", " ABC ").put("updated_at", "2026-05-01T10:00:00+00:00"))
                .put(new JSONObject().put("numero_licence", "").put("updated_at", "2026-05-01T10:00:00Z"))
                .put(new JSONObject().put("updated_at", "2026-05-01T10:00:00Z"));
        Map<String, Instant> m = ComparaisonBase.distant(lignes, "numero_licence");
        assertEquals(1, m.size());
        assertEquals(T, m.get("abc"));
    }

    @Test
    @DisplayName("CB-U09 : distantLiaison — clé « licence|uuid », lignes incomplètes ignorées")
    void distant_liaison() {
        JSONArray lignes = new JSONArray()
                .put(new JSONObject().put("updated_at", "2026-05-01T10:00:00Z")
                        .put("pilotes", new JSONObject().put("numero_licence", "L1"))
                        .put("epreuves", new JSONObject().put("uuid", "U1")))
                .put(new JSONObject().put("updated_at", "2026-05-01T10:00:00Z")
                        .put("pilotes", new JSONObject().put("numero_licence", "L2")))
                .put(new JSONObject().put("updated_at", "2026-05-01T10:00:00Z")
                        .put("pilotes", new JSONObject().put("numero_licence", ""))
                        .put("epreuves", new JSONObject().put("uuid", "U3")));
        Map<String, Instant> m = ComparaisonBase.distantLiaison(lignes);
        assertEquals(1, m.size());
        assertTrue(m.containsKey("l1|u1"));
    }
}
