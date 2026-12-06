package com.pps.parapente.sync;

import com.pps.parapente.util.DossierDonnees;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.Properties;

/**
 * Paramètres de connexion à Supabase, enregistrés dans sync.properties du dossier de données
 * Le club peut changer d'URL/clé sans recompiler l'application
 *
 */
public class SyncConfig {

    private static final Path FICHIER = DossierDonnees.fichier("sync.properties");
    private static final String RESSOURCE_DEFAUT = "/com/pps/parapente/local.properties";
    /** Propriété système des tests : ignorer les valeurs par défaut livrées dans le .jar */
    static final String PROPRIETE_SANS_DEFAUT = "pps.sync.sansDefaut";
    public static final DateTimeFormatter FORMAT_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private String url = "";
    private String cleAnon = "";
    private String derniereSync = "";

    public static SyncConfig charger() {
        SyncConfig config = new SyncConfig();
        if (Files.exists(FICHIER)) {
            Properties props = new Properties();
            try (InputStream in = Files.newInputStream(FICHIER)) {
                props.load(in);
                config.url = props.getProperty("supabase.url", "");
                config.cleAnon = props.getProperty("supabase.anonKey", "");
                config.derniereSync = props.getProperty("supabase.derniereSync", "");
            } catch (IOException ignorée) {
                // Fichier illisible : on repart sur une configuration vide plutôt que de bloquer l'application.
            }
        }
        if (!config.estConfigure()) appliquerDefauts(config);
        return config;
    }

    /** Complète l'URL et la clé manquantes avec celles livrées dans le .jar s'il y en a une évidemment */
    private static void appliquerDefauts(SyncConfig config) {
        if (Boolean.getBoolean(PROPRIETE_SANS_DEFAUT)) return;
        try (InputStream in = SyncConfig.class.getResourceAsStream(RESSOURCE_DEFAUT)) {
            if (in == null) return; // pas de valeurs par défaut dans ce .jar
            Properties defauts = new Properties();
            defauts.load(in);
            if (config.url == null || config.url.isBlank()) config.url = defauts.getProperty("supabase.url", "").trim();
            if (config.cleAnon == null || config.cleAnon.isBlank()) config.cleAnon = defauts.getProperty("supabase.anonKey", "").trim();
        } catch (IOException ignorée) {
            // valeurs par défaut illisibles
        }
    }

    public void sauvegarder() {
        Properties props = new Properties();
        props.setProperty("supabase.url", url == null ? "" : url.trim());
        props.setProperty("supabase.anonKey", cleAnon == null ? "" : cleAnon.trim());
        props.setProperty("supabase.derniereSync", derniereSync == null ? "" : derniereSync);
        try {
            if (FICHIER.getParent() != null) Files.createDirectories(FICHIER.getParent());
            try (OutputStream out = Files.newOutputStream(FICHIER)) {
                props.store(out, "Configuration de synchronisation Supabase - PPS Championnat (ne pas partager publiquement)");
            }
        } catch (IOException e) {
            throw new RuntimeException("Impossible d'enregistrer la configuration de synchronisation.", e);
        }
    }

    public boolean estConfigure() {
        return url != null && !url.isBlank() && cleAnon != null && !cleAnon.isBlank();
    }

    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }

    public String getCleAnon() { return cleAnon; }
    public void setCleAnon(String cleAnon) { this.cleAnon = cleAnon; }


    public String getDerniereSync() { return derniereSync; }
    public void setDerniereSync(String derniereSync) { this.derniereSync = derniereSync; }
}
