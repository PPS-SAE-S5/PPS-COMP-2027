package com.pps.parapente.controller;
import com.pps.parapente.util.MessageErreurUtil;

import com.pps.parapente.dao.InscriptionDAO;
import com.pps.parapente.model.*;
import com.pps.parapente.service.CalculService;
import com.pps.parapente.service.EpreuveService;
import com.pps.parapente.service.PiloteService;
import com.pps.parapente.service.RappelSynchroService;
import com.pps.parapente.util.SceneManager;
import com.pps.parapente.util.SessionManager;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.sql.SQLException;
import java.util.*;

/**
 * Écran de saisie des résultats : la liste des champs à saisir est générée
 * DYNAMIQUEMENT selon les variables définies pour l'épreuve sélectionnée
 * (aucun champ n'est codé en dur, tout vient de la configuration de l'épreuve).
 */
public class SaisieResultatsController {

    @FXML private ComboBox<Epreuve> comboEpreuve;
    @FXML private ComboBox<Pilote> comboPilote;
    @FXML private VBox conteneurChampsDynamiques;
    @FXML private CheckBox checkDisqualifie;
    @FXML private TextField champMotif;
    @FXML private Label labelErreur;
    @FXML private Label labelInfo;
    @FXML private Button boutonEnregistrer;

    // Bandeau de synchronisation
    @FXML private HBox bandeauSynchro;
    @FXML private Label labelSynchro;
    @FXML private ProgressIndicator indicateurSynchro;
    @FXML private Button boutonSynchro;

    @FXML private TableView<Resultat> tableResultats;
    @FXML private TableColumn<Resultat, String> colPiloteNom;
    @FXML private TableColumn<Resultat, String> colValeurs;
    @FXML private TableColumn<Resultat, Double> colPoints;
    @FXML private TableColumn<Resultat, String> colDisqualifie;

    private final EpreuveService epreuveService = new EpreuveService();
    private final PiloteService piloteService = new PiloteService();
    private final CalculService calculService = new CalculService();
    private final InscriptionDAO inscriptionDAO = new InscriptionDAO();
    private final RappelSynchroService rappelSynchro = new RappelSynchroService();

    private final Map<String, TextField> champsDynamiques = new LinkedHashMap<>();
    private List<Pilote> tousLesPilotes = new ArrayList<>();

    @FXML
    public void initialize() {
        configurerColonnesResultats();
        chargerEpreuves();
        actualiserBandeauSynchro();

        comboEpreuve.valueProperty().addListener((obs, ancien, nouveau) -> {
            if (nouveau != null) {
                genererChampsDynamiques(nouveau);
                chargerPilotesInscrits(nouveau);
                chargerTableResultats(nouveau);
            }
        });

        comboPilote.valueProperty().addListener((obs, ancien, nouveau) -> {
            if (nouveau != null && comboEpreuve.getValue() != null) {
                preRemplirSiResultatExistant(comboEpreuve.getValue(), nouveau);
            }
        });
    }

    private void configurerColonnesResultats() {
        colPiloteNom.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(
                c.getValue().getPilote() != null ? c.getValue().getPilote().getNomComplet() : "?"));
        colValeurs.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(
                formaterValeurs(c.getValue().getValeurs())));
        colPoints.setCellValueFactory(c -> new javafx.beans.property.SimpleDoubleProperty(c.getValue().getPoints()).asObject());
        colDisqualifie.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(
                c.getValue().isDisqualifie() ? "Oui" : ""));
    }

    private String formaterValeurs(Map<String, Double> valeurs) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Double> e : valeurs.entrySet()) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(e.getKey()).append("=").append(e.getValue());
        }
        return sb.toString();
    }

    private void chargerEpreuves() {
        try {
            List<Epreuve> actives = epreuveService.listerToutes().stream().filter(Epreuve::isActif).toList();
            comboEpreuve.setItems(FXCollections.observableArrayList(actives));
            tousLesPilotes = piloteService.listerTous();
        } catch (SQLException e) {
            afficherErreur("Erreur de chargement : " + MessageErreurUtil.traduire(e));
        }
    }

    private void genererChampsDynamiques(Epreuve epreuve) {
        conteneurChampsDynamiques.getChildren().clear();
        champsDynamiques.clear();
        List<TextField> champsEnOrdre = new ArrayList<>();
        for (EpreuveParametre param : epreuve.getParametres()) {
            Label label = new Label(param.toString() + (param.isObligatoire() ? " *" : ""));
            TextField champ = new TextField();
            champ.setPromptText("Valeur numérique");
            champsDynamiques.put(param.getNomVariable(), champ);
            champsEnOrdre.add(champ);
            conteneurChampsDynamiques.getChildren().addAll(label, champ);
        }
        /* 
         ** Appuyer sur Entrée passe au champ suivant (comme un tableau Excel) au lieu de
         ** valider/recharger l'écran à chaque champ : seule la touche Entrée sur le DERNIER
         ** champ enregistre le résultat, une seule fois. 
         */
        for (int i = 0; i < champsEnOrdre.size(); i++) {
            TextField champActuel = champsEnOrdre.get(i);
            TextField champSuivant = (i < champsEnOrdre.size() - 1) ? champsEnOrdre.get(i + 1) : null;
            champActuel.setOnAction(evenement -> {
                evenement.consume();
                if (champSuivant != null) champSuivant.requestFocus();
                else enregistrerResultat();
            });
        }
        if (epreuve.getParametres().isEmpty()) {
            conteneurChampsDynamiques.getChildren().add(new Label("Aucune variable définie pour cette épreuve."));
        }
    }

    private void chargerPilotesInscrits(Epreuve epreuve) {
        try {
            List<Integer> inscritsIds = inscriptionDAO.listerPilotesInscrits(epreuve.getId());
            List<Pilote> inscrits = tousLesPilotes.stream().filter(p -> inscritsIds.contains(p.getId())).toList();
            comboPilote.setItems(FXCollections.observableArrayList(inscrits));
        } catch (SQLException e) {
            afficherErreur("Erreur de chargement des inscrits : " + MessageErreurUtil.traduire(e));
        }
    }

    private void chargerTableResultats(Epreuve epreuve) {
        try {
            List<Resultat> resultats = new com.pps.parapente.service.ClassementService().calculerClassementEpreuve(epreuve);
            /*  
             ** .getItems().setAll(...) plutôt que .setItems(nouvelle liste) : conserve la position
             ** de défilement du tableau au lieu de la remettre en haut à chaque actualisation.
            */
            tableResultats.getItems().setAll(resultats);
        } catch (SQLException e) {
            afficherErreur("Erreur de chargement des résultats : " + MessageErreurUtil.traduire(e));
        }
    }

    private void preRemplirSiResultatExistant(Epreuve epreuve, Pilote pilote) {
        try {
            var resultatOpt = new com.pps.parapente.dao.ResultatDAO().trouver(epreuve.getId(), pilote.getId());
            checkDisqualifie.setSelected(false);
            champMotif.clear();
            for (TextField champ : champsDynamiques.values()) champ.clear();
            resultatOpt.ifPresent(r -> {
                checkDisqualifie.setSelected(r.isDisqualifie());
                for (Map.Entry<String, Double> e : r.getValeurs().entrySet()) {
                    TextField champ = champsDynamiques.get(e.getKey());
                    if (champ != null) champ.setText(String.valueOf(e.getValue()));
                }
            });
        } catch (SQLException e) {
            afficherErreur("Erreur : " + MessageErreurUtil.traduire(e));
        }
    }

    @FXML
    private void enregistrerResultat() {
        masquerMessages();
        Epreuve epreuve = comboEpreuve.getValue();
        Pilote pilote = comboPilote.getValue();
        if (epreuve == null || pilote == null) {
            afficherErreur("Choisissez une épreuve et un pilote.");
            return;
        }

        Map<String, Double> valeurs = new LinkedHashMap<>();
        try {
            for (Map.Entry<String, TextField> entree : champsDynamiques.entrySet()) {
                String texte = entree.getValue().getText();
                if (texte == null || texte.isBlank()) continue;
                valeurs.put(entree.getKey(), Double.parseDouble(texte.trim().replace(",", ".")));
            }
        } catch (NumberFormatException e) {
            afficherErreur("Toutes les valeurs saisies doivent être numériques.");
            return;
        }

        boolean disqualifie = checkDisqualifie.isSelected();
        String motif = champMotif.getText() != null && !champMotif.getText().isBlank() ? champMotif.getText().trim() : null;
        String saisiPar = SessionManager.getUtilisateurConnecte() != null
                ? SessionManager.getUtilisateurConnecte().getIdentifiant() : "inconnu";

        try {
            if (epreuve.getModeCalcul() == ModeCalcul.FORMULE) {
                calculService.calculerEtEnregistrerFormule(epreuve, pilote, valeurs, disqualifie, saisiPar, motif);
            } else {
                calculService.enregistrerValeurBareme(epreuve, pilote, valeurs, disqualifie, saisiPar, motif);
            }
            champMotif.clear();
            afficherInfo("Résultat enregistré pour " + pilote.getNomComplet() + ".");
            chargerTableResultats(epreuve);
            actualiserBandeauSynchro();
        } catch (IllegalStateException | IllegalArgumentException e) {
            afficherErreur("Erreur de calcul : " + MessageErreurUtil.traduire(e));
        } catch (SQLException e) {
            afficherErreur("Erreur d'enregistrement : " + MessageErreurUtil.traduire(e));
        }
    }

    // Bandeau de synchronisation

    /** Couleur et texte du bandeau selon les scores pas encore envoyés */
    private void actualiserBandeauSynchro() {
        try {
            afficherBandeau(rappelSynchro.etat(), null);
        } catch (SQLException e) {
            colorerBandeau(RappelSynchroService.Etat.A_ENVOYER);
            labelSynchro.setText("État de la synchronisation inconnu : " + MessageErreurUtil.traduire(e));
        }
    }

    /** complement : texte ajouté après l'état ou null */
    private void afficherBandeau(RappelSynchroService.Bandeau bandeau, String complement) {
        colorerBandeau(bandeau.getEtat());
        labelSynchro.setText(complement == null ? bandeau.getMessage() : complement + " " + bandeau.getMessage());
        boutonSynchro.setDisable(!bandeau.isConfigure());
    }

    private void colorerBandeau(RappelSynchroService.Etat etat) {
        bandeauSynchro.getStyleClass().removeAll("synchro-a-jour", "synchro-a-envoyer");
        bandeauSynchro.getStyleClass().add(etat == RappelSynchroService.Etat.A_JOUR ? "synchro-a-jour" : "synchro-a-envoyer");
    }

    /**
     * Synchronisation des scores sans quitter la page
     */
    @FXML
    private void synchroniserScores() {
        boutonSynchro.setDisable(true);
        boutonSynchro.setText("Synchronisation…");
        boutonEnregistrer.setDisable(true);
        comboEpreuve.setDisable(true);
        comboPilote.setDisable(true);
        indicateurSynchro.setVisible(true);
        indicateurSynchro.setManaged(true);
        labelSynchro.setText("Synchronisation des scores avec la base en ligne…");

        Thread tache = new Thread(() -> {
            RappelSynchroService.Resultat resultat = rappelSynchro.synchroniserScores();
            Platform.runLater(() -> terminerSynchro(resultat));
        }, "synchro-rapide-resultats");
        tache.setDaemon(true);
        tache.start();
    }

    private void terminerSynchro(RappelSynchroService.Resultat resultat) {
        indicateurSynchro.setVisible(false);
        indicateurSynchro.setManaged(false);
        boutonSynchro.setText("Synchroniser les scores");
        boutonEnregistrer.setDisable(false);
        comboEpreuve.setDisable(false);
        comboPilote.setDisable(false);
        try {
            RappelSynchroService.Bandeau bandeau = rappelSynchro.etat();
            if (resultat.isReussi()) {
                afficherBandeau(bandeau, resultat.getMessage());
            } else {
                // Échec : le bandeau reste rouge tant que des scores attendent
                afficherBandeau(bandeau, null);
                labelSynchro.setText(resultat.getMessage());
            }
        } catch (SQLException e) {
            actualiserBandeauSynchro();
        }
        // Les scores reçus changent la liste des résultats affichés
        if (comboEpreuve.getValue() != null) chargerTableResultats(comboEpreuve.getValue());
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
