package com.pps.parapente.dao;

import com.pps.parapente.util.DossierDonnees;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Gère la connexion à la base H2 embarquée, stockée en LOCAL dans un fichier
 * du dossier de données de l'utilisateur (voir DossierDonnees, issue #55). Aucune connexion internet n'est requise :
 * cela répond à l'exigence "stockage des données en local en cas d'absence d'internet".
 */
public final class DatabaseManager {

    // Fichier local : <dossier de données>/pps_championnat.mv.db
    private static final String USER = "sa";
    private static final String PASSWORD = "";

    private static Connection connexionUnique;

    private DatabaseManager() {}

    public static synchronized Connection getConnection() throws SQLException {
        if (connexionUnique == null || connexionUnique.isClosed()) {
            try {
                DossierDonnees.preparer();
            } catch (IOException e) {
                throw new SQLException("Impossible de créer le dossier de données local "
                        + DossierDonnees.racine(), e);
            }
            connexionUnique = DriverManager.getConnection(urlBase(), USER, PASSWORD);
        }
        return connexionUnique;
    }

    /**
     * Initialise le schéma (tables) à partir de db/schema.sql si elles n'existent pas encore.
     * Appelé une fois au démarrage de l'application.
     */
    public static void initialiserSchema() {
        try (InputStream in = DatabaseManager.class.getResourceAsStream("/db/schema.sql")) {
            if (in == null) {
                throw new RuntimeException("Fichier /db/schema.sql introuvable dans les ressources");
            }
            // UTF-8 explicite : sinon, sous Windows avec Java 17, « invité » serait mal lu (encodage système)
            String script = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            script = script.replaceAll("(?m)^\\s*--.*$", "");
            Connection conn = getConnection();
            try (Statement stmt = conn.createStatement()) {
                // H2 accepte l'exécution de plusieurs instructions séparées par ';' via execute()
                for (String instruction : script.split(";")) {
                    String sql = instruction.trim();
                    if (!sql.isEmpty()) {
                        stmt.execute(sql);
                    }
                }
            }
        } catch (Exception e) {
            throw new RuntimeException("Erreur lors de l'initialisation de la base locale", e);
        }
    }

    public static Path getDataDirectory() {
        return DossierDonnees.racine();
    }

    /** URL JDBC de la base ; barres obliques pour que H2 accepte aussi les chemins Windows */
    static String urlBase() {
        String chemin = DossierDonnees.fichier(DossierDonnees.NOM_BASE).toString().replace('\\', '/');
        return "jdbc:h2:file:" + chemin + ";AUTO_SERVER=TRUE";
    }
}
