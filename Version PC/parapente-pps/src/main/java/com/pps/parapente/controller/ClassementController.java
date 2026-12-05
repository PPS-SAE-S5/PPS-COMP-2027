package com.pps.parapente.controller;
import com.pps.parapente.util.MessageErreurUtil;

import com.pps.parapente.model.Epreuve;
import com.pps.parapente.model.FiltreCategorie;
import com.pps.parapente.model.FiltreGenre;
import com.pps.parapente.model.LigneClassement;
import com.pps.parapente.model.Resultat;
import com.pps.parapente.model.Role;
import com.pps.parapente.model.Utilisateur;
import com.pps.parapente.service.AuthService;
import com.pps.parapente.service.ClassementService;
import com.pps.parapente.service.EpreuveService;
import com.pps.parapente.service.ExportClassementExcelService;
import com.pps.parapente.util.SceneManager;
import com.pps.parapente.util.SessionManager;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.stage.FileChooser;

import java.io.File;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/**
 * Deux vues dans cet écran :
 *  - Classement général : rang, pilote, total, une colonne PAR épreuve (générées dynamiquement).
 *  - Détail par épreuve : classement complet (avec les valeurs brutes saisies) d'UNE épreuve à la fois,
 *    réservé aux épreuves dont "afficher le classement" est coché. Accessible à tous les rôles,
 *    y compris Pilote et Comité des pilotes.
 */
public class ClassementController {

    @FXML private Button boutonRetour;
    @FXML private ComboBox<FiltreGenre> comboFiltreGenre;
    @FXML private ComboBox<FiltreCategorie> comboFiltreCategorie;
    @FXML private Label labelFiltre;

    @FXML private TableView<LigneClassement> tableClassement;

    @FXML private ComboBox<Epreuve> comboEpreuveDetail;
    @FXML private TableView<Resultat> tableDetailEpreuve;
    @FXML private TableColumn<Resultat, Number> colDetailRang;
    @FXML private TableColumn<Resultat, String> colDetailPilote;
    @FXML private TableColumn<Resultat, String> colDetailDepartement;
    @FXML private TableColumn<Resultat, String> colDetailGenre;
    @FXML private TableColumn<Resultat, String> colDetailCategorie;
    @FXML private TableColumn<Resultat, String> colDetailValeurs;
    @FXML private TableColumn<Resultat, Number> colDetailPoints;
    @FXML private TableColumn<Resultat, String> colDetailDisqualifie;

    private final ClassementService classementService = new ClassementService();
    private final EpreuveService epreuveService = new EpreuveService();
    private final AuthService authService = new AuthService();

    @FXML
    public void initialize() {
        if (estPilote()) {
            /* Le pilote n'a pas de tableau de bord : le bouton sert à se déconnecter */ 
            boutonRetour.setText("Déconnexion");
        }
        configurerColonnesDetail();
        /* Filtre Général / Hommes / Femmes */
        comboFiltreGenre.setItems(FXCollections.observableArrayList(FiltreGenre.values()));
        comboFiltreGenre.setValue(FiltreGenre.GENERAL);
        comboFiltreGenre.valueProperty().addListener((obs, ancien, nouveau) -> actualiser());
        /* Filtre Toutes catégories / Pompiers / Open */
        comboFiltreCategorie.setItems(FXCollections.observableArrayList(FiltreCategorie.values()));
        comboFiltreCategorie.setValue(FiltreCategorie.TOUTES);
        comboFiltreCategorie.valueProperty().addListener((obs, ancien, nouveau) -> actualiser());
        comboEpreuveDetail.valueProperty().addListener((obs, ancien, nouveau) -> chargerDetailEpreuve(nouveau));
        actualiser();
    }

    @FXML
    private void actualiser() {
        try {
            construireColonnesClassementGeneral();
            FiltreGenre filtre = filtreCourant();
            FiltreCategorie categorie = categorieCourante();
            List<LigneClassement> classement = classementService.calculerClassementGeneral(filtre, categorie);
            tableClassement.getItems().setAll(classement);

            boolean filtreGenre = filtre != FiltreGenre.GENERAL;
            boolean filtreCategorie = categorie != FiltreCategorie.TOUTES;
            boolean afficherNote = filtreGenre || filtreCategorie;
            String selection = (filtreGenre ? filtre.getLibelle() : "")
                    + (filtreGenre && filtreCategorie ? " · " : "")
                    + (filtreCategorie ? categorie.getLibelle() : "");
            labelFiltre.setText(afficherNote
                    ? "Classement « " + selection + " » : les rangs sont recalculés parmi ces pilotes."
                      + (filtreGenre ? " Les pilotes dont le genre n'est pas renseigné n'apparaissent que dans le classement général." : "")
                    : "");
            labelFiltre.setVisible(afficherNote);
            labelFiltre.setManaged(afficherNote);

            chargerListeEpreuvesAffichables();
            /* Recharge explicitement le détail : si l'épreuve sélectionnée n'a pas changé, aucun événement n'est émis */
            chargerDetailEpreuve(comboEpreuveDetail.getValue());
        } catch (SQLException e) {
            new Alert(Alert.AlertType.ERROR, "Erreur de calcul du classement : " + MessageErreurUtil.traduire(e)).showAndWait();
        }
    }
    
    /* Export Excel (issue #49) : reprend les filtres affichés */
    @FXML
    private void exporterExcel() {
        FileChooser choix = new FileChooser();
        choix.setTitle("Exporter les classements");
        choix.setInitialFileName("classements_" + filtreCourant().name().toLowerCase(java.util.Locale.ROOT)
                + "_" + categorieCourante().name().toLowerCase(java.util.Locale.ROOT) + ".xlsx");
        choix.getExtensionFilters().add(new FileChooser.ExtensionFilter("Classeur Excel (*.xlsx)", "*.xlsx"));
        File fichier = choix.showSaveDialog(tableClassement.getScene().getWindow());
        if (fichier == null) return;
        try {
            new ExportClassementExcelService().exporter(fichier.toPath(), filtreCourant(), categorieCourante());
            new Alert(Alert.AlertType.INFORMATION, "Classements exportés : " + fichier.getName()).showAndWait();
        } catch (IOException e) {
            new Alert(Alert.AlertType.ERROR,
                    "Impossible d'écrire le fichier. Fermez-le s'il est ouvert dans Excel.").showAndWait();
        } catch (SQLException e) {
            new Alert(Alert.AlertType.ERROR, "Erreur d'export : " + MessageErreurUtil.traduire(e)).showAndWait();
        }
    }

    /* Classement général */ 

    private void construireColonnesClassementGeneral() throws SQLException {
        tableClassement.getColumns().clear();

        TableColumn<LigneClassement, Number> colRang = new TableColumn<>("Rang");
        colRang.setCellValueFactory(c -> new javafx.beans.property.SimpleIntegerProperty(c.getValue().getRang()));
        colRang.setPrefWidth(60);

        TableColumn<LigneClassement, String> colPilote = new TableColumn<>("Pilote");
        colPilote.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(
                c.getValue().getPilote().getNomComplet()));
        colPilote.setPrefWidth(180);

        TableColumn<LigneClassement, String> colDepartement = new TableColumn<>("Département");
        colDepartement.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(
                c.getValue().getPilote().getDepartement()));
        colDepartement.setPrefWidth(150);

        TableColumn<LigneClassement, String> colGenre = new TableColumn<>("Genre");
        colGenre.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(
                c.getValue().getPilote().getGenre() != null ? c.getValue().getPilote().getGenre() : ""));
        colGenre.setPrefWidth(70);

        TableColumn<LigneClassement, String> colCategorie = new TableColumn<>("Catégorie");
        colCategorie.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(
                c.getValue().getPilote().getCategorie().getLibelle()));
        colCategorie.setPrefWidth(80);

        tableClassement.getColumns().addAll(colRang, colPilote, colDepartement, colGenre, colCategorie);

        List<Epreuve> epreuvesComptees = epreuveService.listerToutes().stream()
                .filter(Epreuve::isActif)
                .filter(Epreuve::isCompteDansGeneral)
                .filter(Epreuve::isAfficherClassement) /*  check si la case "afficher le classement ou non" est respecter */
                .toList();

        for (Epreuve epreuve : epreuvesComptees) {
            TableColumn<LigneClassement, Number> colEpreuve = new TableColumn<>(epreuve.getNom());
            colEpreuve.setPrefWidth(120);
            colEpreuve.setCellValueFactory(c -> new javafx.beans.property.SimpleDoubleProperty(
                    c.getValue().getPointsParEpreuve().getOrDefault(epreuve.getId(), 0.0)));
            tableClassement.getColumns().add(colEpreuve);
        }

        TableColumn<LigneClassement, Number> colTotal = new TableColumn<>("TOTAL");
        colTotal.setPrefWidth(90);
        colTotal.setCellValueFactory(c -> new javafx.beans.property.SimpleDoubleProperty(c.getValue().getTotalPoints()));
        colTotal.setStyle("-fx-font-weight: bold;");
        tableClassement.getColumns().add(colTotal);
    }

    /* Détail par épreuve */ 

    private void configurerColonnesDetail() {
        colDetailRang.setCellValueFactory(c -> new javafx.beans.property.SimpleIntegerProperty(
                tableDetailEpreuve.getItems().indexOf(c.getValue()) + 1));
        colDetailPilote.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(
                c.getValue().getPilote() != null ? c.getValue().getPilote().getNomComplet() : "?"));
        colDetailDepartement.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(
                c.getValue().getPilote() != null ? c.getValue().getPilote().getDepartement() : ""));
        colDetailGenre.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(
                c.getValue().getPilote() != null && c.getValue().getPilote().getGenre() != null
                        ? c.getValue().getPilote().getGenre() : ""));
        colDetailCategorie.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(
                c.getValue().getPilote() != null ? c.getValue().getPilote().getCategorie().getLibelle() : ""));
        colDetailValeurs.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(
                formaterValeurs(c.getValue().getValeurs())));
        colDetailPoints.setCellValueFactory(c -> new javafx.beans.property.SimpleDoubleProperty(c.getValue().getPoints()));
        colDetailDisqualifie.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(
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

    private void chargerListeEpreuvesAffichables() throws SQLException {
        Epreuve selectionActuelle = comboEpreuveDetail.getValue();
        List<Epreuve> affichables = epreuveService.listerToutes().stream()
                .filter(Epreuve::isAfficherClassement)
                .toList();
        comboEpreuveDetail.setItems(FXCollections.observableArrayList(affichables));
        if (selectionActuelle != null && affichables.contains(selectionActuelle)) {
            comboEpreuveDetail.setValue(selectionActuelle);
        } else if (!affichables.isEmpty()) {
            comboEpreuveDetail.setValue(affichables.get(0));
        }
    }

    private void chargerDetailEpreuve(Epreuve epreuve) {
        if (epreuve == null) {
            tableDetailEpreuve.getItems().clear();
            return;
        }
        try {
            /* Résultats triés par points décroissants = classement de cette seule épreuve */ 
            List<Resultat> resultats = classementService.calculerClassementEpreuve(epreuve, filtreCourant(), categorieCourante());
            tableDetailEpreuve.getItems().setAll(resultats);
            tableDetailEpreuve.refresh(); /* pour recalculer les rangs affichés (basés sur la position dans la liste) */
        } catch (SQLException e) {
            new Alert(Alert.AlertType.ERROR, "Erreur de chargement du détail : " + MessageErreurUtil.traduire(e)).showAndWait();
        }
    }

    private FiltreGenre filtreCourant() {
        FiltreGenre f = comboFiltreGenre.getValue();
        return f != null ? f : FiltreGenre.GENERAL;
    }

    private FiltreCategorie categorieCourante() {
        FiltreCategorie c = comboFiltreCategorie.getValue();
        return c != null ? c : FiltreCategorie.TOUTES;
    }

    private boolean estPilote() {
        Utilisateur u = SessionManager.getUtilisateurConnecte();
        return u != null && u.getRole() == Role.PILOTE;
    }

    @FXML
    private void retour() {
        if (estPilote()) {
            authService.seDeconnecter();
            SceneManager.naviguerVers("login.fxml", "Connexion");
        } else {
            SceneManager.naviguerVers("dashboard.fxml", "Tableau de bord");
        }
    }
}
