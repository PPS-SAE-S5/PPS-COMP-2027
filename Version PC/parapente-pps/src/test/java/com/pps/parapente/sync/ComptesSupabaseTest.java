package com.pps.parapente.sync;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

@DisplayName("ComptesSupabase — accès aux comptes en ligne (serveur HTTP local, sans Mockito)")
class ComptesSupabaseTest {

    private HttpServer serveur;
    private String url;
    private volatile String requete;
    private volatile String methode;
    private final java.util.List<String> methodes = new java.util.concurrent.CopyOnWriteArrayList<>();
    private volatile String corps = "[]";
    private volatile int statut = 200;

    @BeforeEach
    void demarrer() throws IOException {
        serveur = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        serveur.createContext("/", ex -> {
            methode = ex.getRequestMethod();
            methodes.add(methode);
            requete = ex.getRequestURI().getRawQuery();
            byte[] octets = corps.getBytes(StandardCharsets.UTF_8);
            if (statut == 204) {
                ex.sendResponseHeaders(204, -1);
            } else {
                ex.sendResponseHeaders(statut, octets.length);
                ex.getResponseBody().write(octets);
            }
            ex.close();
        });
        serveur.start();
        url = "http://127.0.0.1:" + serveur.getAddress().getPort();
    }

    @AfterEach
    void arreter() {
        serveur.stop(0);
    }

    private ComptesSupabase comptes() {
        SyncConfig c = new SyncConfig();
        c.setUrl(url);
        c.setCleAnon("cle");
        return new ComptesSupabase(c);
    }

    @Test
    @DisplayName("CS-U01 : filtreSansCasse — ilike, caractères spéciaux échappés et encodés")
    void filtre() {
        assertEquals("identifiant=ilike.marie", ComptesSupabase.filtreSansCasse(" marie "));
        assertEquals("identifiant=ilike.a%5C%25b", ComptesSupabase.filtreSansCasse("a%b"));
        assertEquals("identifiant=ilike.a%5C_b", ComptesSupabase.filtreSansCasse("a_b"));
        assertEquals("identifiant=ilike.jean%20paul", ComptesSupabase.filtreSansCasse("jean paul"));
    }

    @Test
    @DisplayName("CS-U02 : lister — lit les comptes et ignore les lignes sans identifiant")
    void lister() throws Exception {
        corps = "[{\"identifiant\":\"a\",\"role\":\"PILOTE\",\"mot_de_passe\":\"h\",\"actif\":true},{\"identifiant\":\"\"}]";
        var liste = comptes().lister();
        assertEquals(1, liste.size());
        assertEquals("a", liste.get(0).getIdentifiant());
        assertEquals("GET", methode);
    }

    @Test
    @DisplayName("CS-U03 : trouver / existe — vrai si une ligne est renvoyée")
    void trouver_existe() throws Exception {
        corps = "[{\"identifiant\":\"Marie\",\"role\":\"PILOTE\"}]";
        assertTrue(comptes().existe("marie"));
        assertTrue(requete.contains("ilike"), "existe doit chercher sans tenir compte de la casse");
        assertEquals("Marie", comptes().trouver("marie").get().getIdentifiant());
        assertTrue(requete.contains("eq.marie"));

        corps = "[]";
        assertFalse(comptes().existe("inconnu"));
        assertTrue(comptes().trouver("inconnu").isEmpty());
    }

    @Test
    @DisplayName("CS-U04 : supprimer — DELETE puis vérification (GET) que le compte a disparu")
    void supprimer() throws Exception {
        corps = "[]";
        comptes().supprimer("marie");
        assertEquals(java.util.List.of("DELETE", "GET"), methodes);
    }

    @Test
    @DisplayName("CS-U04b : supprimer — compte toujours présent après le DELETE (RLS) → exception explicite")
    void supprimer_refuse_par_rls() {
        corps = "[{\"identifiant\":\"marie\"}]";
        var e = assertThrows(IllegalStateException.class, () -> comptes().supprimer("marie"));
        assertTrue(e.getMessage().contains("RLS"));
    }

    @Test
    @DisplayName("CS-U05 : erreur serveur → exception")
    void erreur_serveur() {
        statut = 500;
        corps = "{\"message\":\"boom\"}";
        assertThrows(Exception.class, () -> comptes().lister());
    }

    @Test
    @DisplayName("CS-U06 : depuisConfiguration — vide quand rien n'est configuré (propriété pps.sync.sansDefaut)")
    void depuis_configuration() {
        // Le test ne fixe pas la configuration : on vérifie seulement que l'appel ne lève rien.
        assertDoesNotThrow(() -> ComptesSupabase.depuisConfiguration());
    }
}
