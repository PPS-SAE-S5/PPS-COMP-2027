package com.pps.parapente.controller;
import com.pps.parapente.util.MessageErreurUtil;

import com.pps.parapente.model.Role;
import com.pps.parapente.model.Sponsor;
import com.pps.parapente.model.Utilisateur;
import com.pps.parapente.service.AuthService;
import com.pps.parapente.service.AuthService.StatutConnexion;
import com.pps.parapente.service.ChargementDonneesService;
import com.pps.parapente.util.MessageDemarrage;
import com.pps.parapente.util.SceneManager;
import com.pps.parapente.util.SessionManager;
import com.pps.parapente.util.SponsorConfig;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public class LoginController {

    @FXML private TextField champIdentifiant;
    @FXML private PasswordField champMotDePasse;
    /** Même mot de passe, affiché en clair quand l'œil est activé */
    @FXML private TextField champMotDePasseVisible;
    @FXML private ToggleButton boutonOeil;
    @FXML private Label labelErreur;
    @FXML private Label labelInfo;
    @FXML private Button boutonConnexion;
    @FXML private Button boutonInvite;
    @FXML private VBox zoneChargement;
    @FXML private VBox zoneSponsors;
    @FXML private FlowPane listeSponsors;

    /** Taille maximale d'un logo de sponsor, en pixels */
    private static final double LOGO_HAUTEUR_MAX = 70;
    private static final double LOGO_LARGEUR_MAX = 240;

    private final AuthService authService = new AuthService();

    static final String MESSAGE_COMPTE_HORS_LIGNE = "Ce compte n'a encore jamais été utilisé sur cet ordinateur. "
            + "Une connexion Internet est nécessaire pour le charger depuis la base en ligne.";

    /** Icônes du bouton afficher/cacher */
    private static final String ICONE_OEIL = "M12 4.5C7 4.5 2.73 7.61 1 12c1.73 4.39 6 7.5 11 7.5s9.27-3.11 11-7.5c-1.73-4.39-6-7.5-11-7.5z"
            + "M12 17c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5zm0-8c-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3-1.34-3-3-3z";
    private static final String ICONE_OEIL_BARRE = "M12 7c2.76 0 5 2.24 5 5 0 .65-.13 1.26-.36 1.83l2.92 2.92c1.51-1.26 2.7-2.89 "
            + "3.43-4.75-1.73-4.39-6-7.5-11-7.5-1.4 0-2.74.25-3.98.7l2.16 2.16C10.74 7.13 11.35 7 12 7z"
            + "M2 4.27l2.28 2.28.46.46C3.08 8.3 1.78 10.02 1 12c1.73 4.39 6 7.5 11 7.5 1.55 0 3.03-.3 4.38-.84l.42.42"
            + "L19.73 22 21 20.73 3.27 3 2 4.27z"
            + "M7.53 9.8l1.55 1.55c-.05.21-.08.43-.08.65 0 1.66 1.34 3 3 3 .22 0 .44-.03.65-.08l1.55 1.55c-.67.33-1.41.53-2.2.53"
            + "-2.76 0-5-2.24-5-5 0-.79.2-1.53.53-2.2zm4.31-.78l3.15 3.15.02-.16c0-1.66-1.34-3-3-3l-.17.01z";

    @FXML
    private void initialize() {
        afficherSponsors();
        afficherMessageDemarrage();
        preparerOeil();
    }

    /** Les deux champs partagent le même texte : seul l'affichage change. */
    private void preparerOeil() {
        champMotDePasseVisible.textProperty().bindBidirectional(champMotDePasse.textProperty());
        champMotDePasseVisible.managedProperty().bind(champMotDePasseVisible.visibleProperty());
        majIconeOeil();
    }

    /** Bouton afficher/cacher : affiche ou masque le mot de passe sans perdre la saisie ni la position du curseur. */
    @FXML
    private void basculerMotDePasse() {
        boolean afficher = boutonOeil.isSelected();
        TextField avant = afficher ? champMotDePasse : champMotDePasseVisible;
        TextField apres = afficher ? champMotDePasseVisible : champMotDePasse;
        int curseur = avant.getCaretPosition();
        champMotDePasseVisible.setVisible(afficher);
        champMotDePasse.setVisible(!afficher);
        apres.requestFocus();
        apres.positionCaret(curseur);
        majIconeOeil();
    }

    private void majIconeOeil() {
        boolean affiche = boutonOeil.isSelected();
        SVGPath icone = new SVGPath();
        icone.setContent(affiche ? ICONE_OEIL_BARRE : ICONE_OEIL);
        icone.getStyleClass().add("icone-oeil");
        icone.setScaleX(0.75);
        icone.setScaleY(0.75);
        boutonOeil.setGraphic(icone);
        String texte = affiche ? "Masquer le mot de passe" : "Afficher le mot de passe";
        boutonOeil.setTooltip(new Tooltip(texte));
        boutonOeil.setAccessibleText(texte);
    }

    /** Message de l'écran de chargement */
    private void afficherMessageDemarrage() {
        String message = MessageDemarrage.prendre();
        labelInfo.setText(message);
        labelInfo.setVisible(!message.isEmpty());
        labelInfo.setManaged(!message.isEmpty());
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

        // En arrière-plan : un compte absent de cet ordinateur est cherché dans la base en ligne
        definirAttente(true);
        Thread tache = new Thread(() -> {
            StatutConnexion statut;
            String erreur = null;
            try {
                statut = authService.connecterAvecChargement(identifiant, motDePasse);
            } catch (SQLException e) {
                statut = null;
                erreur = "Erreur d'accès à la base locale : " + MessageErreurUtil.traduire(e);
            } catch (RuntimeException e) {
                statut = null;
                erreur = "Erreur pendant la connexion : " + MessageErreurUtil.traduire(e);
            }
            StatutConnexion resultat = statut;
            String messageErreur = erreur;
            Platform.runLater(() -> terminerConnexion(resultat, messageErreur));
        }, "connexion");
        tache.setDaemon(true);
        tache.start();
    }

    private void terminerConnexion(StatutConnexion statut, String erreurBase) {
        definirAttente(false);
        if (erreurBase != null) {
            afficherErreur(erreurBase);
        } else if (statut == StatutConnexion.CONNECTE) {
            chargerDonneesPuisOuvrir(SessionManager.getUtilisateurConnecte());
        } else if (statut == StatutConnexion.COMPTE_A_CHARGER_HORS_LIGNE) {
            afficherErreur(MESSAGE_COMPTE_HORS_LIGNE);
        } else {
            afficherErreur("Identifiant ou mot de passe incorrect.");
        }
    }

    /** Pendant la connexion : boutons désactivés, pour éviter un double clic */
    private void definirAttente(boolean attente) {
        boutonConnexion.setDisable(attente);
        boutonInvite.setDisable(attente);
        boutonConnexion.setText(attente ? "Connexion…" : "Se connecter");
    }

    @FXML
    private void etreInvite() {

        try {
            Optional<Utilisateur> utilisateur = authService.seConnecter("invité", "invitationPPS");
            if (utilisateur.isPresent()) {
                chargerDonneesPuisOuvrir(utilisateur.get());
            } else {
                afficherErreur("Le compte invité a un problème.");
            }
        } catch (SQLException e) {
            afficherErreur("Erreur d'accès à la base locale : " + MessageErreurUtil.traduire(e));
        }
    }

    /**
     * Après une connexion réussie : 
     * Récupère les données de la base en ligne en arrière-plan puis ouvre l'app.
     * En cas d'échec (hors ligne), l'application s'ouvre quand même avec les données de cet ordinateur et un avertissement.
     */
    private void chargerDonneesPuisOuvrir(Utilisateur utilisateur) {
        definirAttente(true);
        boutonConnexion.setText("Chargement des données…");
        labelErreur.setVisible(false);
        labelErreur.setManaged(false);
        zoneChargement.setVisible(true);
        zoneChargement.setManaged(true);

        Thread tache = new Thread(() -> {
            ChargementDonneesService.Resultat resultat = new ChargementDonneesService().charger();
            Platform.runLater(() -> {
                ouvrirPageAccueil(utilisateur);
                if (resultat.getEtat() == ChargementDonneesService.Etat.ECHEC) {
                    avertir(resultat.getMessage());
                }
            });
        }, "chargement-donnees");
        tache.setDaemon(true);
        tache.start();
    }

    /** Avertissement affiché par-dessus l'écran qui vient de s'ouvrir */
    private void avertir(String message) {
        Alert alerte = new Alert(Alert.AlertType.WARNING, message);
        alerte.setTitle("Données non mises à jour");
        alerte.setHeaderText("Base en ligne non disponible");
        alerte.initOwner(SceneManager.getStagePrincipal());
        alerte.show();
    }

    /** Le pilote arrive directement sur le classement et les autres rôles sur le tableau de bord. */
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
