package com.pps.parapente.vue;

import com.pps.parapente.service.RappelSynchroService;
import com.pps.parapente.util.MessageErreurUtil;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;

import java.sql.SQLException;
import java.util.function.Consumer;

/**
 * Bandeau de synchronisation partagé
 */
public class BandeauSynchro extends HBox {

    private final Label label = new Label();
    private final ProgressIndicator indicateur = new ProgressIndicator();
    private final Button bouton = new Button();

    private RappelSynchroService service;
    private Consumer<Boolean> verrouillage = enCours -> { };
    private Runnable apresSynchro = () -> { };

    public BandeauSynchro() {
        getStyleClass().add("bandeau-synchro");
        setAlignment(Pos.CENTER_LEFT);
        setSpacing(12);

        label.setWrapText(true);
        label.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(label, Priority.ALWAYS);

        indicateur.setPrefSize(20, 20);
        indicateur.setVisible(false);
        indicateur.setManaged(false);

        bouton.getStyleClass().add("bouton-secondaire");
        bouton.setOnAction(e -> synchroniser());

        getChildren().addAll(label, indicateur, bouton);
    }

    /**
     * Relie le bandeau à son service et affiche l'état actuel
     */
    public void brancher(RappelSynchroService service, Consumer<Boolean> verrouillage, Runnable apresSynchro) {
        this.service = service;
        if (verrouillage != null) this.verrouillage = verrouillage;
        if (apresSynchro != null) this.apresSynchro = apresSynchro;
        bouton.setText(service.getTexteBouton());
        actualiser();
    }

    /** Relit l'état dans la base locale. A appeler après chaque création ou modification sur l'écran */
    public void actualiser() {
        if (service == null) return;
        try {
            afficher(service.etat(), null);
        } catch (SQLException e) {
            colorer(RappelSynchroService.Etat.A_ENVOYER);
            label.setText("État de la synchronisation inconnu : " + MessageErreurUtil.traduire(e));
        }
    }

    private void afficher(RappelSynchroService.Bandeau bandeau, String complement) {
        colorer(bandeau.getEtat());
        label.setText(complement == null ? bandeau.getMessage() : complement + " " + bandeau.getMessage());
        bouton.setDisable(!bandeau.isConfigure());
    }

    private void colorer(RappelSynchroService.Etat etat) {
        getStyleClass().removeAll("synchro-a-jour", "synchro-a-envoyer");
        getStyleClass().add(etat == RappelSynchroService.Etat.A_JOUR ? "synchro-a-jour" : "synchro-a-envoyer");
    }

    /** Synchronisation rapide en arrière-plan */
    private void synchroniser() {
        if (service == null) return;
        String texteBouton = bouton.getText();
        bouton.setDisable(true);
        bouton.setText("Synchronisation…");
        indicateur.setVisible(true);
        indicateur.setManaged(true);
        label.setText("Synchronisation avec la base en ligne…");
        verrouillage.accept(true);

        Thread tache = new Thread(() -> {
            RappelSynchroService.Resultat resultat = service.synchroniser();
            Platform.runLater(() -> terminer(resultat, texteBouton));
        }, "synchro-rapide");
        tache.setDaemon(true);
        tache.start();
    }

    private void terminer(RappelSynchroService.Resultat resultat, String texteBouton) {
        indicateur.setVisible(false);
        indicateur.setManaged(false);
        bouton.setText(texteBouton);
        verrouillage.accept(false);
        try {
            RappelSynchroService.Bandeau bandeau = service.etat();
            if (resultat.isReussi()) {
                afficher(bandeau, resultat.getMessage());
            } else {
                // Échec : le bandeau reste rouge tant que des éléments attendent
                afficher(bandeau, null);
                label.setText(resultat.getMessage());
            }
        } catch (SQLException e) {
            actualiser();
        }
        apresSynchro.run();
    }
}
