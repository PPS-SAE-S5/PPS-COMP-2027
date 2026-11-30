package com.pps.parapente.sync;

import org.json.JSONArray;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Lecture des comptes dans la table "utilisateurs"
 */
public class ComptesSupabase implements SourceComptesDistants {

    /** Ecran de chargement reste pas bloqué */
    static final Duration DELAI = Duration.ofSeconds(15);

    /** Toutes les colonnes (SyncService)  fonctionne même si la table en ligne n'a pas exactement les mêmes colonnes que Base-de-donnees/schema.sql */
    private static final String COLONNES = "*";

    private final SupabaseClient client;

    public ComptesSupabase(SyncConfig config) {
        this.client = new SupabaseClient(config.getUrl(), config.getCleAnon(), DELAI);
    }

    /** Source configurée */
    public static Optional<SourceComptesDistants> depuisConfiguration() {
        SyncConfig config = SyncConfig.charger();
        return config.estConfigure() ? Optional.of(new ComptesSupabase(config)) : Optional.empty();
    }

    @Override
    public List<CompteDistant> lister() throws Exception {
        return lire(client.recuperer("utilisateurs", COLONNES));
    }

    @Override
    public Optional<CompteDistant> trouver(String identifiant) throws Exception {
        String valeur = URLEncoder.encode(identifiant.trim(), StandardCharsets.UTF_8).replace("+", "%20");
        List<CompteDistant> comptes = lire(client.recupererOu("utilisateurs", COLONNES, "identifiant=eq." + valeur));
        return comptes.isEmpty() ? Optional.empty() : Optional.of(comptes.get(0));
    }

    private static List<CompteDistant> lire(JSONArray lignes) {
        List<CompteDistant> comptes = new ArrayList<>();
        for (int i = 0; i < lignes.length(); i++) {
            CompteDistant c = CompteDistant.depuisJson(lignes.getJSONObject(i));
            if (c != null) comptes.add(c);
        }
        return comptes;
    }
}
