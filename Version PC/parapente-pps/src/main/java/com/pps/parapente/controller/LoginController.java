package com.pps.parapente.controller;
import com.pps.parapente.util.MessageErreurUtil;

import com.pps.parapente.model.Role;
import com.pps.parapente.model.Sponsor;
import com.pps.parapente.model.Utilisateur;
import com.pps.parapente.service.AuthService;
import com.pps.parapente.util.SceneManager;
import com.pps.parapente.util.SponsorConfig;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public class LoginController {

    @FXML private TextField champIdentifiant;
    @FXML private PasswordField champMotDePasse;
    @FXML private Label labelErreur;
    @FXML private VBox zoneSponsors;
    @FXML private FlowPane listeSponsors;

    /** Taille maximale d'un logo de sponsor, en pixels */
    private static final double LOGO_HAUTEUR_MAX = 70;
    private static final double LOGO_LARGEUR_MAX = 240;

    private final AuthService authService = new AuthService();

    @FXML
    private void initialize() {
        afficherSponsors();
    }

    /** Affiche les sponsors */
    private void afficherSponsors() {
        List<Sponsor> sponsors = SponsorConfig.charger();
        listeSponsors.getChildren().clear();
        for (Sponsor sponsor : sponsors) {
            listeSponsors.getChildren().add(creerVignette(sponsor));
        }
        boolean afficher = !sponsors.isEmpty();
        zoneSponsors.setVisible(afficher);
        zoneSponsors.setManaged(afficher);
    }

    /** Logo du sponsor ou son nom */
    private Node creerVignette(Sponsor sponsor) {
        Optional<String> adresse = SponsorConfig.trouverLogo(sponsor);
        if (adresse.isPresent()) {
            Image image = new Image(adresse.get(), LOGO_LARGEUR_MAX, LOGO_HAUTEUR_MAX, true, true);
            if (!image.isError()) {
                ImageView vue = new ImageView(image);
                vue.setAccessibleText(sponsor.getNom());
                Tooltip.install(vue, new Tooltip(sponsor.getNom()));
                return vue;
            }
        }
        Label nom = new Label(sponsor.getNom());
        nom.getStyleClass().add("nom-sponsor");
        return nom;
    }

    @FXML
    private void seConnecter() {
        String identifiant = champIdentifiant.getText().trim();
        String motDePasse = champMotDePasse.getText();

        if (identifiant.isEmpty() || motDePasse.isEmpty()) {
            afficherErreur("Veuillez saisir votre identifiant et votre mot de passe.");
            return;
        }

        try {
            Optional<Utilisateur> utilisateur = authService.seConnecter(identifiant, motDePasse);
            if (utilisateur.isPresent()) {
                ouvrirPageAccueil(utilisateur.get());
            } else {
                afficherErreur("Identifiant ou mot de passe incorrect.");
            }
        } catch (SQLException e) {
            afficherErreur("Erreur d'accès à la base locale : " + MessageErreurUtil.traduire(e));
        }
    }

    @FXML
    private void etreInvite() {

        try {
            Optional<Utilisateur> utilisateur = authService.seConnecter("invité", "invitationPPS");
            if (utilisateur.isPresent()) {
                ouvrirPageAccueil(utilisateur.get());
            } else {
                afficherErreur("Le compte invité a un problème.");
            }
        } catch (SQLException e) {
            afficherErreur("Erreur d'accès à la base locale : " + MessageErreurUtil.traduire(e));
        }
    }

    /** Le pilote arrive directement sur le classement ; les autres rôles sur le tableau de bord. */
    private void ouvrirPageAccueil(Utilisateur utilisateur) {
        if (utilisateur.getRole() == Role.PILOTE) {
            SceneManager.naviguerVers("classement.fxml", "Classement général");
        } else {
            SceneManager.naviguerVers("dashboard.fxml", "Tableau de bord");
        }
    }

    private void afficherErreur(String message) {
        labelErreur.setText(message);
        labelErreur.setVisible(true);
        labelErreur.setManaged(true);
    }
}
