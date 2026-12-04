package com.pps.parapente.sync;

import com.pps.parapente.dao.DatabaseManager;
import org.json.JSONArray;
import org.json.JSONObject;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Compare la base locale à la base en ligne pour l'indicateur de l'accueil
 */
public class ComparaisonBase {

    /** Délai maximal de chaque lecture */
    static final Duration DELAI = Duration.ofSeconds(10);

    /** Écart toléré entre deux dates (arrondis de stockage) */
    static final Duration TOLERANCE = Duration.ofSeconds(1);

    /** Nombre de lignes en retard par table */
    public static final class Ecart {
        private final Map<String, Integer> parTable;

        Ecart(Map<String, Integer> parTable) {
            this.parTable = parTable;
        }

        public int getTotal() {
            return parTable.values().stream().mapToInt(Integer::intValue).sum();
        }

        /** Tables qui ont au moins une ligne en retard : "pilotes" → 2 */
        public Map<String, Integer> getParTable() {
            Map<String, Integer> nonVides = new LinkedHashMap<>();
            parTable.forEach((table, n) -> { if (n > 0) nonVides.put(table, n); });
            return nonVides;
        }
    }

    private final SupabaseClient client;

    public ComparaisonBase(SyncConfig config) {
        this.client = new SupabaseClient(config.getUrl(), config.getCleAnon(), DELAI);
    }

    /** Lit la base en ligne et la base locale et exception si la base en ligne est injoignable */
    public Ecart comparer() throws Exception {
        Connection conn = DatabaseManager.getConnection();
        Map<String, Integer> parTable = new LinkedHashMap<>();
        parTable.put("pilotes", compter(
                local(conn, "SELECT numero_licence AS cle, updated_at FROM pilotes"),
                distant(client.recuperer("pilotes", "numero_licence,updated_at"), "numero_licence")));
        parTable.put("épreuves", compter(
                local(conn, "SELECT uuid AS cle, updated_at FROM epreuves"),
                distant(client.recuperer("epreuves", "uuid,updated_at"), "uuid")));
        parTable.put("journées", compter(
                local(conn, "SELECT uuid AS cle, updated_at FROM journees"),
                distant(client.recuperer("journees", "uuid,updated_at"), "uuid")));
        parTable.put("ateliers", compter(
                local(conn, "SELECT uuid AS cle, updated_at FROM ateliers"),
                distant(client.recuperer("ateliers", "uuid,updated_at"), "uuid")));
        parTable.put("inscriptions", compter(
                local(conn, "SELECT p.numero_licence || '|' || e.uuid AS cle, i.updated_at FROM inscriptions_epreuve i "
                        + "JOIN pilotes p ON p.id = i.pilote_id JOIN epreuves e ON e.id = i.epreuve_id"),
                distantLiaison(client.recuperer("inscriptions_epreuve", "updated_at,pilotes(numero_licence),epreuves(uuid)"))));
        parTable.put("résultats", compter(
                local(conn, "SELECT p.numero_licence || '|' || e.uuid AS cle, r.updated_at FROM resultats r "
                        + "JOIN pilotes p ON p.id = r.pilote_id JOIN epreuves e ON e.id = r.epreuve_id"),
                distantLiaison(client.recuperer("resultats", "updated_at,pilotes(numero_licence),epreuves(uuid)"))));
        return new Ecart(parTable);
    }

    /**
     * Nombre de lignes en ligne absentes ici ou modifiées en ligne plus récemment
     */
    static int compter(Map<String, Instant> local, Map<String, Instant> distant) {
        int enRetard = 0;
        for (Map.Entry<String, Instant> ligne : distant.entrySet()) {
            if (!local.containsKey(ligne.getKey())) {
                enRetard++;
                continue;
            }
            Instant dateLocale = local.get(ligne.getKey());
            Instant dateEnLigne = ligne.getValue();
            if (dateEnLigne != null && (dateLocale == null || dateEnLigne.isAfter(dateLocale.plus(TOLERANCE)))) {
                enRetard++;
            }
        }
        return enRetard;
    }

    static String cle(String valeur) {
        return valeur == null ? "" : valeur.trim().toLowerCase(Locale.ROOT);
    }

    private static Map<String, Instant> local(Connection conn, String sql) throws SQLException {
        Map<String, Instant> lignes = new HashMap<>();
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                Timestamp ts = rs.getTimestamp("updated_at");
                lignes.put(cle(rs.getString("cle")), ts != null ? ts.toInstant() : null);
            }
        }
        return lignes;
    }

    /** Table à clé simple (numéro de licence ou uuid) */
    static Map<String, Instant> distant(JSONArray lignes, String colonneCle) {
        Map<String, Instant> resultat = new HashMap<>();
        for (int i = 0; i < lignes.length(); i++) {
            JSONObject r = lignes.getJSONObject(i);
            String cle = r.optString(colonneCle, "");
            if (cle.isBlank()) continue;
            resultat.put(cle(cle), CompteDistant.lireDate(r.optString("updated_at", null)));
        }
        return resultat;
    }

    /** Inscriptions et résultats */
    static Map<String, Instant> distantLiaison(JSONArray lignes) {
        Map<String, Instant> resultat = new HashMap<>();
        for (int i = 0; i < lignes.length(); i++) {
            JSONObject r = lignes.getJSONObject(i);
            JSONObject pilote = r.optJSONObject("pilotes");
            JSONObject epreuve = r.optJSONObject("epreuves");
            if (pilote == null || epreuve == null) continue;
            String licence = pilote.optString("numero_licence", "");
            String uuid = epreuve.optString("uuid", "");
            if (licence.isBlank() || uuid.isBlank()) continue;
            resultat.put(cle(licence + "|" + uuid), CompteDistant.lireDate(r.optString("updated_at", null)));
        }
        return resultat;
    }
}
