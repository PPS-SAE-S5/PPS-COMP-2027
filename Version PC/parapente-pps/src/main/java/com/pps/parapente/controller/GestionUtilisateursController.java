package com.pps.parapente.controller;

import com.pps.parapente.service.VerificationComptesService;
import com.pps.parapente.dao.UtilisateurDAO;
import com.pps.parapente.model.Role;
import com.pps.parapente.model.Utilisateur;
import com.pps.parapente.service.CreationCompteService;
import com.pps.parapente.service.RappelSynchroService;
import com.pps.parapente.service.SuppressionCompteService;
import com.pps.parapente.util.MessageErreurUtil;
import com.pps.parapente.util.SceneManager;
import com.pps.parapente.util.SecuriteUtil;
import com.pps.parapente.util.SessionManager;
import com.pps.parapente.vue.BandeauSynchro;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;

import java.sql.SQLException;

public class GestionUtilisateursController {

    @FXML private TableView<Utilisateur> tableUtilisateurs;
    @FXML private Button boutonCreer;
    // Bandeau de synchronisation des comptes
    @FXML private BandeauSynchro bandeauSynchro;
    @FXML private TableColumn<Utilisateur, String> colIdentifiant;
    @FXML private TableColumn<Utilisateur, String> colRole;
    @FXML private TableColumn<Utilisateur, String> colActif;

    @FXML private TextField champIdentifiant;
    @FXML private PasswordField champMotDePasse;
    @FXML private ComboBox<Role> champRole;
    @FXML private Label labelErreur;
    @FXML private Label labelInfo;

    @FXML private Label labelCompteSelectionne;
    @FXML private Button boutonActiver;
    @FXML private PasswordField champNouveauMotDePasse;

    private final UtilisateurDAO utilisateurDAO = new UtilisateurDAO();
    private final ObservableList<Utilisateur> donnees = FXCollections.observableArrayList();

    @FXML
    public void initialize() {
        colIdentifiant.setCellValueFactory(new PropertyValueFactory<>("identifiant"));
        colRole.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(c.getValue().getRole().getLibelle()));
        colActif.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(c.getValue().isActif() ? "Oui" : "Non"));
        tableUtilisateurs.setItems(donnees);

        champRole.setItems(FXCollections.observableArrayList(Role.values()));

        tableUtilisateurs.getSelectionModel().selectedItemProperty().addListener((obs, ancien, nouveau) -> afficherSelection(nouveau));
        afficherSelection(null);

        // Les comptes ne changent pas pendant l'envoi donc tableau et formulaires bloqués
        bandeauSynchro.brancher(RappelSynchroService.pourComptes(), enCours -> {
            tableUtilisateurs.setDisable(enCours);
            champIdentifiant.setDisable(enCours);
            champMotDePasse.setDisable(enCours);
            champRole.setDisable(enCours);
            champNouveauMotDePasse.setDisable(enCours);
            boutonActiver.setDisable(enCours);
            boutonCreer.setDisable(enCours);
        }, () -> afficherSelection(tableUtilisateurs.getSelectionModel().getSelectedItem()));

        chargerDonnees();
    }

    private void chargerDonnees() {
        try {
            // Le compte invité n'est pas géré en local : il est recréé au démarrage et ne doit être ni modifié ni supprimé
            donnees.setAll(utilisateurDAO.listerTous().stream()
                    .filter(u -> !VerificationComptesService.COMPTE_INVITE.equalsIgnoreCase(u.getIdentifiant().trim()))
                    .toList());
            bandeauSynchro.actualiser();
            /* Recharge aussi la sélection affichée (son statut actif a pu changer) */
            Utilisateur selection = tableUtilisateurs.getSelectionModel().getSelectedItem();
            afficherSelection(selection);
        } catch (SQLException e) {
            afficherErreur("Erreur de chargement : " + MessageErreurUtil.traduire(e));
        }
    }

    private void afficherSelection(Utilisateur u) {
        if (u == null) {
            labelCompteSelectionne.setText("Sélectionnez un compte dans le tableau pour l'activer/désactiver ou changer son mot de passe.");
            boutonActiver.setText("Activer / Désactiver le compte");
            boutonActiver.setDisable(true);
            champNouveauMotDePasse.setDisable(true);
        } else {
            labelCompteSelectionne.setText(u.getIdentifiant() + " (" + u.getRole().getLibelle() + ") — " +
                    (u.isActif() ? "compte actif" : "compte désactivé"));
            boutonActiver.setText(u.isActif() ? "Désactiver ce compte" : "Réactiver ce compte");
            boutonActiver.setDisable(false);
            champNouveauMotDePasse.setDisable(false);
        }
    }

    @FXML
    private void creerCompte() {
        String identifiant = champIdentifiant.getText().trim();
        String motDePasse = champMotDePasse.getText();
        Role role = champRole.getValue();

        if (identifiant.isEmpty() || motDePasse.isEmpty() || role == null) {
            afficherErreur("Identifiant, mot de passe et rôle sont obligatoires.");
            return;
        }

        // En arrière-plan : l'identifiant est vérifié dans la base en ligne
        masquerMessages();
        afficherInfo("Vérification de l'identifiant « " + identifiant + " »…");
        boutonCreer.setDisable(true);
        Thread tache = new Thread(() -> {
            CreationCompteService.Resultat resultat = null;
            String erreur = null;
            try {
                resultat = new CreationCompteService().creer(identifiant, motDePasse, role);
            } catch (SQLException | RuntimeException e) {
                erreur = "Erreur de création : " + MessageErreurUtil.traduire(e);
            }
            CreationCompteService.Resultat fin = resultat;
            String messageErreur = erreur;
            Platform.runLater(() -> {
                boutonCreer.setDisable(false);
                masquerMessages();
                if (messageErreur != null) {
                    afficherErreur(messageErreur);
                } else if (fin.getEtat() != CreationCompteService.Etat.CREE) {
                    afficherErreur(fin.getMessage());
                } else {
                    champIdentifiant.clear();
                    champMotDePasse.clear();
                    champRole.setValue(null);
                    chargerDonnees();
                    afficherInfo(fin.getMessage());
                }
            });
        }, "creation-compte");
        tache.setDaemon(true);
        tache.start();
    }

    /** Active ou désactive le compte sélectionné (un compte désactivé ne peut plus se connecter, question de logique finalement... */
    @FXML
    private void basculerActif() {
        Utilisateur selection = tableUtilisateurs.getSelectionModel().getSelectedItem();
        if (selection == null) {
            afficherErreur("Sélectionnez d'abord un compte.");
            return;
        }
        if ("admin".equals(selection.getIdentifiant())) {
            afficherErreur("Le compte administrateur par défaut ne peut pas être désactivé.");
            return;
        }
        if (estCompteConnecte(selection)) {
            afficherErreur("Vous ne pouvez pas désactiver le compte avec lequel vous êtes connecté.");
            return;
        }
        try {
            boolean nouvelEtat = !selection.isActif();
            utilisateurDAO.definirActif(selection.getId(), nouvelEtat);
            masquerMessages();
            afficherInfo(selection.getIdentifiant() + " a été " + (nouvelEtat ? "réactivé." : "désactivé."));
            chargerDonnees();
        } catch (SQLException e) {
            afficherErreur("Erreur : " + MessageErreurUtil.traduire(e));
        }
    }

    /** Change le mot de passe du compte sélectionné */
    @FXML
    private void changerMotDePasse() {
        Utilisateur selection = tableUtilisateurs.getSelectionModel().getSelectedItem();
        if (selection == null) {
            afficherErreur("Sélectionnez d'abord un compte.");
            return;
        }
        String nouveau = champNouveauMotDePasse.getText();
        if (nouveau == null || nouveau.isEmpty()) {
            afficherErreur("Saisissez le nouveau mot de passe dans le champ prévu.");
            return;
        }
        try {
            utilisateurDAO.mettreAJourMotDePasse(selection.getId(), SecuriteUtil.hacher(nouveau));
            champNouveauMotDePasse.clear();
            masquerMessages();
            afficherInfo("Mot de passe mis à jour pour " + selection.getIdentifiant() + ".");
            bandeauSynchro.actualiser();
        } catch (SQLException e) {
            afficherErreur("Erreur : " + MessageErreurUtil.traduire(e));
        }
    }

    @FXML
    private void supprimerCompte() {
        Utilisateur selection = tableUtilisateurs.getSelectionModel().getSelectedItem();
        if (selection == null) {
            afficherErreur("Sélectionnez un compte à supprimer.");
            return;
        }
        if ("admin".equals(selection.getIdentifiant())) {
            afficherErreur("Le compte administrateur par défaut ne peut pas être supprimé.");
            return;
        }
        if (estCompteConnecte(selection)) {
            afficherErreur("Vous ne pouvez pas supprimer le compte avec lequel vous êtes connecté.");
            return;
        }
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION,
                "Supprimer définitivement le compte « " + selection.getIdentifiant() + " » ?",
                ButtonType.OK, ButtonType.CANCEL);
        confirmation.setTitle("Confirmation");
        confirmation.setHeaderText("Suppression d'un compte");
        confirmation.initOwner(SceneManager.getStagePrincipal());
        if (confirmation.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;

        // En arrière-plan : le compte est d'abord supprimé en ligne
        masquerMessages();
        afficherInfo("Suppression du compte « " + selection.getIdentifiant() + " »…");
        tableUtilisateurs.setDisable(true);
        Thread tache = new Thread(() -> {
            SuppressionCompteService.Resultat resultat = null;
            String erreur = null;
            try {
                resultat = new SuppressionCompteService().supprimer(selection);
            } catch (SQLException | RuntimeException e) {
                erreur = "Erreur de suppression : " + MessageErreurUtil.traduire(e);
            }
            SuppressionCompteService.Resultat fin = resultat;
            String messageErreur = erreur;
            Platform.runLater(() -> {
                tableUtilisateurs.setDisable(false);
                if (messageErreur != null) {
                    afficherErreur(messageErreur);
                } else if (fin.getEtat() == SuppressionCompteService.Etat.ECHEC_EN_LIGNE) {
                    afficherErreur(fin.getMessage());
                } else {
                    afficherInfo(fin.getMessage());
                    chargerDonnees();
                }
            });
        }, "suppression-compte");
        tache.setDaemon(true);
        tache.start();
    }

    private boolean estCompteConnecte(Utilisateur u) {
        Utilisateur connecte = SessionManager.getUtilisateurConnecte();
        return connecte != null && connecte.getId() == u.getId();
    }

    @FXML
    private void retour() {
        SceneManager.naviguerVers("dashboard.fxml", "Tableau de bord");
    }

    private void afficherErreur(String message) {
        labelInfo.setVisible(false); labelInfo.setManaged(false);
        labelErreur.setText(message);
        labelErreur.setVisible(true);
        labelErreur.setManaged(true);
    }

    private void afficherInfo(String message) {
        labelErreur.setVisible(false); labelErreur.setManaged(false);
        labelInfo.setText(message);
        labelInfo.setVisible(true);
        labelInfo.setManaged(true);
    }

    private void masquerMessages() {
        labelErreur.setVisible(false); labelErreur.setManaged(false);
        labelInfo.setVisible(false); labelInfo.setManaged(false);
    }
}
