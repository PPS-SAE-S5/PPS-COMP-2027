package com.pps.parapente.util;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/**
 * Dossier des données locales de l'application :
 *
 * Emplacement indépendant de l'endroit où se trouve le .jar :
 * - Windows : %APPDATA%\PPS_local
 * - macOS : ~/Library/Application Support/PPS_local
 * - Linux : $XDG_DATA_HOME/PPS_local, ou ~/.local/share/PPS_local
 */
public final class DossierDonnees {

    public static final String NOM_DOSSIER = "PPS_local";
    public static final String PROPRIETE = "pps.dossier.donnees";

    /** Nom du fichier de la base */
    public static final String NOM_BASE = "pps_championnat";

    /** Ancien emplacement */
    static final Path ANCIEN_DOSSIER = Paths.get("data");

    private static Path racine;
    private static boolean prepare;

    private DossierDonnees() {}

    /** Chemin absolu du dossier de données */
    public static synchronized Path racine() {
        if (racine == null) {
            String force = System.getProperty(PROPRIETE);
            racine = (force != null && !force.isBlank())
                    ? Paths.get(force.trim()).toAbsolutePath()
                    : calculer(System.getProperty("os.name", ""), System.getenv("APPDATA"),
                               System.getenv("XDG_DATA_HOME"), System.getProperty("user.home", "."));
        }
        return racine;
    }

    /** Chemin d'un fichier du dossier de données */
    public static Path fichier(String nom) {
        return racine().resolve(nom);
    }

    /**
     * Crée le dossier s'il n'existe pas et reprend les anciennes données au premier appel
     */
    public static synchronized Path preparer() throws IOException {
        Path dossier = racine();
        if (!prepare) {
            Files.createDirectories(dossier);
            reprendreAnciennesDonnees(ANCIEN_DOSSIER.toAbsolutePath(), dossier);
            prepare = true;
        }
        return dossier;
    }

    /** Emplacement selon le système */
    static Path calculer(String nomSysteme, String appData, String xdgDataHome, String home) {
        String os = nomSysteme == null ? "" : nomSysteme.toLowerCase(Locale.ROOT);
        Path base;
        if (os.contains("win")) {
            base = estRenseigne(appData) ? Paths.get(appData) : Paths.get(home, "AppData", "Roaming");
        } else if (os.contains("mac")) {
            base = Paths.get(home, "Library", "Application Support");
        } else {
            base = estRenseigne(xdgDataHome) ? Paths.get(xdgDataHome) : Paths.get(home, ".local", "share");
        }
        return base.resolve(NOM_DOSSIER).toAbsolutePath();
    }

    private static boolean estRenseigne(String valeur) {
        return valeur != null && !valeur.isBlank();
    }

    /**
     * Copie le contenu de l'ancien dossier dans le nouveau si le nouveau n'a pas encore de base
     * Les fichiers déjà présents dans le nouveau dossier ne sont jamais écrasés
     * Et les fichiers temporaires de H2 (.lock.db, .trace.db) ne sont pas copiés
     *
     * @return true si des données ont été reprises
     */
    static boolean reprendreAnciennesDonnees(Path ancien, Path nouveau) throws IOException {
        Path ancienneBase = ancien.resolve(NOM_BASE + ".mv.db");
        Path nouvelleBase = nouveau.resolve(NOM_BASE + ".mv.db");
        if (!Files.isRegularFile(ancienneBase) || Files.exists(nouvelleBase)) return false;
        if (ancien.toAbsolutePath().normalize().equals(nouveau.toAbsolutePath().normalize())) return false;
        copierDossier(ancien, nouveau);
        return true;
    }

    private static void copierDossier(Path source, Path cible) throws IOException {
        Files.createDirectories(cible);
        try (DirectoryStream<Path> contenu = Files.newDirectoryStream(source)) {
            for (Path element : contenu) {
                String nom = element.getFileName().toString();
                Path destination = cible.resolve(nom);
                if (Files.isDirectory(element)) {
                    copierDossier(element, destination);
                } else if (!nom.endsWith(".lock.db") && !nom.endsWith(".trace.db") && !Files.exists(destination)) {
                    Files.copy(element, destination, StandardCopyOption.COPY_ATTRIBUTES);
                }
            }
        }
    }
}
