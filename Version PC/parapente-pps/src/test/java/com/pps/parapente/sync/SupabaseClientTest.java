package com.pps.parapente.sync;

import com.sun.net.httpserver.HttpServer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests de SupabaseClient contre un petit serveur HTTP local (com.sun.net.httpserver, inclus dans le JDK) :
 * aucun accès au vrai Supabase, aucun mock. Le serveur garde la dernière requête reçue.
 */
class SupabaseClientTest {

    private HttpServer serveur;
    private String url;
    private int nbRequetes;
    private volatile String methode;
    private volatile String chemin;
    private volatile String requeteBrute;
    private volatile String corpsRecu;
    private volatile String entetesApikey;
    private volatile String entetesAutorisation;
    private volatile String entetesPrefer;
    private volatile String entetesContentType;

    private volatile int statutReponse = 200;
    private volatile String corpsReponse = "[]";

    @BeforeEach
    void demarrerLeServeur() throws IOException {
        serveur = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        serveur.createContext("/", ex -> {
            nbRequetes++;
            methode = ex.getRequestMethod();
            chemin = ex.getRequestURI().getPath();
            requeteBrute = ex.getRequestURI().getRawQuery();
            entetesApikey = ex.getRequestHeaders().getFirst("apikey");
            entetesAutorisation = ex.getRequestHeaders().getFirst("Authorization");
            entetesPrefer = ex.getRequestHeaders().getFirst("Prefer");
            entetesContentType = ex.getRequestHeaders().getFirst("Content-Type");
            corpsRecu = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] octets = corpsReponse.getBytes(StandardCharsets.UTF_8);
            if (statutReponse == 204) {
                ex.sendResponseHeaders(204, -1);
            } else {
                ex.sendResponseHeaders(statutReponse, octets.length);
                ex.getResponseBody().write(octets);
            }
            ex.close();
        });
        serveur.start();
        url = "http://127.0.0.1:" + serveur.getAddress().getPort();
    }

    @AfterEach
    void arreterLeServeur() {
        serveur.stop(0);
    }

    private SupabaseClient client() {
        return new SupabaseClient(url, "cle-secrete");
    }

    // ---------- recuperer ----------

    @Test
    @DisplayName("recuperer : GET sur /rest/v1/<table> avec le paramètre select encodé")
    void recuperer_requete() throws Exception {
        corpsReponse = "[{\"id\":1},{\"id\":2}]";

        JSONArray lignes = client().recuperer("epreuves", "*,epreuve_parametres(*)");

        assertEquals("GET", methode);
        assertEquals("/rest/v1/epreuves", chemin);
        assertTrue(requeteBrute.startsWith("select="));
        assertEquals("*,epreuve_parametres(*)",
                URLDecoder.decode(requeteBrute.substring("select=".length()), StandardCharsets.UTF_8));
        assertEquals(2, lignes.length());
        assertEquals(2, lignes.getJSONObject(1).getInt("id"));
    }

    @Test
    @DisplayName("En-têtes : apikey, Authorization Bearer et Content-Type JSON")
    void entetes() throws Exception {
        client().recuperer("pilotes", "*");

        assertEquals("cle-secrete", entetesApikey);
        assertEquals("Bearer cle-secrete", entetesAutorisation);
        assertEquals("application/json", entetesContentType);
    }

    @Test
    @DisplayName("Une URL terminée par « / » ne produit pas de double barre")
    void urlAvecSlashFinal() throws Exception {
        new SupabaseClient(url + "/", "k").recuperer("pilotes", "*");

        assertEquals("/rest/v1/pilotes", chemin);
    }

    @Test
    @DisplayName("Erreur HTTP : RuntimeException avec le contexte, le code et le message de Supabase")
    void recuperer_erreurJson() {
        statutReponse = 401;
        corpsReponse = "{\"message\":\"Invalid API key\"}";

        RuntimeException ex = assertThrows(RuntimeException.class, () -> client().recuperer("pilotes", "*"));

        assertTrue(ex.getMessage().contains("pilotes"));
        assertTrue(ex.getMessage().contains("401"));
        assertTrue(ex.getMessage().contains("Invalid API key"));
    }

    @Test
    @DisplayName("Erreur HTTP avec un corps qui n'est pas du JSON : le corps brut est repris")
    void recuperer_erreurTexte() {
        statutReponse = 500;
        corpsReponse = "Bad gateway";

        RuntimeException ex = assertThrows(RuntimeException.class, () -> client().recuperer("pilotes", "*"));

        assertTrue(ex.getMessage().contains("500"));
        assertTrue(ex.getMessage().contains("Bad gateway"));
    }

    @Test
    @DisplayName("Serveur injoignable : exception (aucune réponse silencieuse)")
    void serveurInjoignable() {
        serveur.stop(0);

        assertThrows(Exception.class, () -> client().recuperer("pilotes", "*"));
    }

    // ---------- envoyer ----------

    @Test
    @DisplayName("envoyer : POST d'un tableau d'une ligne, upsert sur la colonne de conflit, renvoie la ligne enregistrée")
    void envoyer() throws Exception {
        corpsReponse = "[{\"id\":5,\"uuid\":\"abc\"}]";
        JSONObject ligne = new JSONObject().put("uuid", "abc").put("nom", "Précision");

        JSONObject enregistree = client().envoyer("epreuves", ligne, "uuid");

        assertEquals("POST", methode);
        assertEquals("/rest/v1/epreuves", chemin);
        assertEquals("on_conflict=uuid", requeteBrute);
        assertTrue(entetesPrefer.contains("merge-duplicates"));
        assertTrue(entetesPrefer.contains("return=representation"));
        JSONArray envoye = new JSONArray(corpsRecu);
        assertEquals(1, envoye.length());
        assertEquals("Précision", envoye.getJSONObject(0).getString("nom"));
        assertEquals(5, enregistree.getInt("id"));
    }

    @Test
    @DisplayName("envoyer : réponse vide => RuntimeException explicite")
    void envoyer_reponseVide() {
        corpsReponse = "[]";

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> client().envoyer("epreuves", new JSONObject().put("nom", "x"), "uuid"));

        assertTrue(ex.getMessage().contains("aucune ligne"));
        assertTrue(ex.getMessage().contains("epreuves"));
    }

    @Test
    @DisplayName("envoyer : erreur HTTP propagée")
    void envoyer_erreur() {
        statutReponse = 409;
        corpsReponse = "{\"message\":\"duplicate key\"}";

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> client().envoyer("pilotes", new JSONObject().put("nom", "x"), "uuid"));

        assertTrue(ex.getMessage().contains("409"));
        assertTrue(ex.getMessage().contains("duplicate key"));
    }

    // ---------- supprimerOu ----------

    @Test
    @DisplayName("supprimerOu : DELETE avec le filtre PostgREST tel quel")
    void supprimerOu() throws Exception {
        statutReponse = 204;

        client().supprimerOu("resultats", "epreuve_id=eq.12");

        assertEquals("DELETE", methode);
        assertEquals("/rest/v1/resultats", chemin);
        assertEquals("epreuve_id=eq.12", requeteBrute);
    }

    @Test
    @DisplayName("supprimerOu : refus du serveur => RuntimeException")
    void supprimerOu_refus() {
        statutReponse = 403;
        corpsReponse = "{\"message\":\"permission denied\"}";

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> client().supprimerOu("resultats", "epreuve_id=eq.12"));

        assertTrue(ex.getMessage().contains("403"));
        assertTrue(ex.getMessage().contains("suppression"));
    }

    // ---------- inserer ----------

    @Test
    @DisplayName("inserer : tableau vide => aucune requête envoyée")
    void inserer_vide() throws Exception {
        client().inserer("historique_points", new JSONArray());

        assertEquals(0, nbRequetes);
    }

    @Test
    @DisplayName("inserer : POST simple du tableau, sans en-tête Prefer ni upsert")
    void inserer() throws Exception {
        JSONArray lignes = new JSONArray()
                .put(new JSONObject().put("nom", "a"))
                .put(new JSONObject().put("nom", "b"));

        client().inserer("historique_points", lignes);

        assertEquals("POST", methode);
        assertEquals("/rest/v1/historique_points", chemin);
        assertNull(requeteBrute);
        assertNull(entetesPrefer);
        assertEquals(2, new JSONArray(corpsRecu).length());
    }
}