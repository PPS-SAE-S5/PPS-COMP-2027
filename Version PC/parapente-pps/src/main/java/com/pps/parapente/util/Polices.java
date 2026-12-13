package com.pps.parapente.util;

import javafx.collections.ListChangeListener;
import javafx.scene.Scene;
import javafx.scene.text.Font;
import javafx.stage.Window;

import java.io.InputStream;
import java.net.URL;

/**
 * Choix de la police de l'application :
 * - "Segoe UI" si elle est installée sur l'ordinateur (Windows)
 * - "Inter" livrée dans le .jar (avec sa licence SIL Open Font) pour macOS et Linux
 */
public final class Polices {

    private static final String DOSSIER = "/com/pps/parapente/polices/";
    private static final String[] FICHIERS_INTER = {"Inter-Regular.ttf", "Inter-Bold.ttf"};

    /** Police retenue qui retourne null si ni Segoe UI ni Inter ne sont disponibles */
    private static String famille;

    private Polices() {
    }

    /** Police retenue au démarrage ("Segoe UI", "Inter") ou si null dans ce cas : police du système */
    public static String famille() {
        return famille;
    }

    public static void charger() {
        String feuille;
        if (Font.getFamilies().contains("Segoe UI")) {
            famille = "Segoe UI";
            feuille = "police-segoe.css";
        } else {
            chargerInter();
            famille = Font.getFamilies().contains("Inter") ? "Inter" : null;
            feuille = "police-inter.css";
        }
        if (famille == null) return; // police du système

        URL url = Polices.class.getResource(DOSSIER + feuille);
        if (url == null) return;
        String css = url.toExternalForm();
        Window.getWindows().addListener((ListChangeListener<Window>) changement -> {
            while (changement.next()) {
                for (Window fenetre : changement.getAddedSubList()) {
                    ajouter(fenetre.getScene(), css);
                }
            }
        });
    }

    private static void ajouter(Scene scene, String css) {
        if (scene != null && !scene.getStylesheets().contains(css)) {
            scene.getStylesheets().add(css);
        }
    }

    private static void chargerInter() {
        for (String fichier : FICHIERS_INTER) {
            try (InputStream in = Polices.class.getResourceAsStream(DOSSIER + fichier)) {
                if (in != null) Font.loadFont(in, 13);
            } catch (Exception e) {
                // police du système à la place
            }
        }
    }
}
