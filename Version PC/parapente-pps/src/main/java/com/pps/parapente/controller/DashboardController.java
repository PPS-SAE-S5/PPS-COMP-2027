package com.pps.parapente.controller;

import com.pps.parapente.model.Role;
import com.pps.parapente.model.Utilisateur;
import com.pps.parapente.service.AuthService;
import com.pps.parapente.service.EtatDonneesService;
import com.pps.parapente.util.SceneManager;
import com.pps.parapente.util.SessionManager;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;

public class DashboardController {

    @FXML private Label labelUtilisateur;
    @FXML private Label etatDonnees;
    @FXML private VBox sectionPreparation;
    @FXML private VBox sectionCompetition;
    @FXML private VBox sectionAdministration;
    @FXML private VBox carteEpreuves;
    @FXML private VBox cartePlanning;
    @FXML private VBox cartePilotes;
    @FXML private VBox carteSaisie;
    @FXML private VBox carteClassement;
    @FXML private VBox carteScoreParticipant;
    @FXML private VBox carteUtilisateurs;
    @FXML private VBox carteHistorique;
    @FXML private VBox carteSync;

    private final AuthService authService = new AuthService();

    @FXML
    public void initialize() {
        Utilisateur u = SessionManager.getUtilisateurConnecte();
        if (u == null) {
            SceneManager.naviguerVers("login.fxml", "Connexion");
            return;
        }
        labelUtilisateur.setText(u.getIdentifiant() + " (" + u.getRole().getLibelle() + ")");
        appliquerDroitsAccesParRole(u.getRole());
        masquerSectionsVides(sectionPreparation, sectionCompetition, sectionAdministration);
        verifierEtatDonnees();
    }

    /**
     * Rectangle sous le bouton de déconnexion : affiche l'état des données.
     */
    private void verifierEtatDonnees() {
        Thread tache = new Thread(() -> {
            EtatDonneesService.Etat etat = new EtatDonneesService().evaluer();
            Platform.runLater(() -> afficherEtatDonnees(etat));
        }, "etat-donnees");
        tache.setDaemon(true);
        tache.start();
    }

    private void afficherEtatDonnees(EtatDonneesService.Etat etat) {
        etatDonnees.setText(etat.getTexte());
        etatDonnees.getStyleClass().removeAll("etat-vert", "etat-orange", "etat-rouge", "etat-gris");
        etatDonnees.getStyleClass().add(switch (etat.getCouleur()) {
            case VERT -> "etat-vert";
            case ORANGE -> "etat-orange";
            case ROUGE -> "etat-rouge";
            case GRIS -> "etat-gris";
        });
        etatDonnees.setTooltip(new Tooltip(etat.getDetail()));
    }

    /**
     * Affiche/masque les cartes du menu selon le rôle connecté.
     * - Administrateur : tout
     * - Responsable de l'épreuve : épreuves, planning, pilotes (lecture), saisie, classement
     * - Bénévole : planning (lecture seule), saisie des résultats, suivi des participants, classement
     * - Pilote : classement uniquement (pas de planning, pas de suivi individuel)
     * - Comité des pilotes : planning (lecture seule) et classement (consultation), pas de suivi individuel
     * L'historique des points (lecture seule) n'est visible que de l'administrateur et du comité des pilotes.
     * Le planning est visible de tous sauf du pilote ; seuls l'administrateur et le responsable peuvent le modifier
     * (voir PlanningController).
     */
    private void appliquerDroitsAccesParRole(Role role) {
        switch (role) {
            case ADMINISTRATEUR -> { /* tout visible par défaut */ }
            case RESPONSABLE_EPREUVE -> masquer(carteUtilisateurs, carteHistorique);
            case BENEVOLE -> masquer(carteUtilisateurs, carteEpreuves, cartePilotes, carteSync, carteHistorique);
            case PILOTE -> masquer(carteUtilisateurs, carteEpreuves, carteSaisie, cartePilotes, cartePlanning, carteSync, carteScoreParticipant, carteHistorique);
            case COMITE_PILOTES -> masquer(carteUtilisateurs, carteEpreuves, carteSaisie, cartePilotes, carteSync, carteScoreParticipant);
        }
    }

    private void masquer(VBox... cartes) {
        for (VBox c : cartes) {
            c.setVisible(false);
            c.setManaged(false);
        }
    }

    /** Masque une section (titre compris) quand toutes ses cartes sont masquées pour le rôle connecté. */
    private void masquerSectionsVides(VBox... sections) {
        for (VBox section : sections) {
            FlowPane cartes = (FlowPane) section.getChildren().get(1);
            boolean uneCarteVisible = cartes.getChildren().stream().anyMatch(Node::isManaged);
            if (!uneCarteVisible) {
                section.setVisible(false);
                section.setManaged(false);
            }
        }
    }

    @FXML private void ouvrirGestionEpreuves() { SceneManager.naviguerVers("gestion_epreuves.fxml", "Gestion des épreuves"); }
    @FXML private void ouvrirPlanning() { SceneManager.naviguerVers("planning.fxml", "Planning de la compétition"); }
    @FXML private void ouvrirGestionPilotes() { SceneManager.naviguerVers("gestion_pilotes.fxml", "Gestion des pilotes"); }
    @FXML private void ouvrirSaisieResultats() { SceneManager.naviguerVers("saisie_resultats.fxml", "Saisie des résultats"); }
    @FXML private void ouvrirSuiviParticipants() { SceneManager.naviguerVers("suivi_participants.fxml", "Suivi des participants"); }
    @FXML private void ouvrirClassement() { SceneManager.naviguerVers("classement.fxml", "Classement général"); }
    @FXML private void ouvrirGestionUtilisateurs() { SceneManager.naviguerVers("gestion_utilisateurs.fxml", "Gestion des comptes"); }
    @FXML private void ouvrirHistorique() { SceneManager.naviguerVers("historique_points.fxml", "Historique des points"); }
    @FXML private void ouvrirSync() { SceneManager.naviguerVers("sync.fxml", "Synchronisation en ligne"); }

    @FXML
    private void seDeconnecter() {
        authService.seDeconnecter();
        SceneManager.naviguerVers("login.fxml", "Connexion");
    }
}
