package com.pps.parapente.controller;

import com.pps.parapente.service.VerificationComptesService;
import com.pps.parapente.sync.SyncService;
import com.pps.parapente.util.MessageDemarrage;
import com.pps.parapente.util.MessageErreurUtil;
import com.pps.parapente.util.SceneManager;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Label;

/**
 * Écran de chargement
 */
public class ChargementController {

    @FXML private Label labelEtape;

    @FXML
    private void initialize() {
        Thread tache = new Thread(this::verifier, "verification-comptes");
        tache.setDaemon(true);
        tache.start();
    }

    private void verifier() {
        try {
            VerificationComptesService.Resultat resultat = new VerificationComptesService()
                    .verifier(etape -> Platform.runLater(() -> labelEtape.setText(etape)));
            MessageDemarrage.definir(resultat.getMessage());
        } catch (Exception e) {
            MessageDemarrage.definir("La vérification des comptes a échoué (" + MessageErreurUtil.traduire(e)
                    + ") : seuls les comptes déjà présents sur cet ordinateur peuvent se connecter.");
        }
        Platform.runLater(() -> SceneManager.naviguerVers("login.fxml", "Connexion"));

        // Après la vérification, et dans le même fil : les deux ne touchent jamais la base en même temps
        SyncService.recevoirAuDemarrageSiActive();
    }
}
