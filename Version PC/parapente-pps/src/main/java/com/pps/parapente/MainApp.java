package com.pps.parapente;

import com.pps.parapente.dao.DatabaseManager;
import com.pps.parapente.util.Polices;
import com.pps.parapente.util.SceneManager;
import javafx.application.Application;
import javafx.stage.Stage;

/**
 * Point d'entrée de l'app
 */
public class MainApp extends Application {

    @Override
    public void start(Stage stagePrincipal) {
        DatabaseManager.initialiserSchema();
        Polices.charger(); // Segoe UI si installée, sinon Inter
        SceneManager.initialiser(stagePrincipal);
        // Écran de chargement : vérifie les comptes puis ouvre la connexion
        SceneManager.naviguerVers("chargement.fxml", "Chargement");
        stagePrincipal.setMinWidth(1200);
        stagePrincipal.setMinHeight(900);
    }

    @Override
    public void stop() {
        // Rien de spécial : H2 flush et ferme le fichier automatiquement
    }

    public static void main(String[] args) {
        launch(args);
    }
}
