package com.pps.parapente.controller;

import com.pps.parapente.model.Atelier;
import com.pps.parapente.model.Creneau;
import com.pps.parapente.model.Epreuve;
import com.pps.parapente.model.Journee;
import com.pps.parapente.model.Role;
import com.pps.parapente.model.Utilisateur;
import com.pps.parapente.service.ExportPdfService;
import com.pps.parapente.service.PlanningService;
import com.pps.parapente.sync.RapportSync;
import com.pps.parapente.sync.SyncConfig;
import com.pps.parapente.sync.SyncService;
import com.pps.parapente.util.MessageErreurUtil;
import com.pps.parapente.util.SceneManager;
import com.pps.parapente.util.SessionManager;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;

import javafx.stage.FileChooser;

import java.awt.Desktop;
import java.io.File;
import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

/**
 * Planning de la compétition : journées (onglets) > créneaux (matin / après-midi) > ateliers > épreuves.
 * Seuls l'administrateur et le responsable de l'épreuve peuvent modifier le planning ;
 * les autres rôles le consultent en lecture seule.
 */
public class PlanningController {

    @FXML private Button boutonNouvelleJournee;
    @FXML private Button boutonNouvelAtelier;
    @FXML private HBox ongletsJournees;
    @FXML private Button flecheGauche;
    @FXML private Button flecheDroite;
    @FXML private HBox actionsJournee;
    @FXML private Label labelJournee;
    @FXML private VBox contenuJournee;
    @FXML private ListView<Epreuve> listeNonAffectees;
    @FXML private Label labelResume;
    @FXML private Button boutonExportPdf;
    @FXML private Button boutonActualiser;
    @FXML private Label labelSynchro;

    private final PlanningService planningService = new PlanningService();
    private final ExportPdfService exportPdfService = new ExportPdfService();
    /** Dossier du dernier export, reproposé au suivant */
    private static File dernierDossierExport;
    private boolean peutModifier;
    private int journeeSelectionneeId = 0;

    /* Limite sur la liste des des journées */ 
    private static final int MAX_ONGLETS = 7;
    private static final double LARGEUR_MIN_ONGLET = 118;
    private static final double ECART_ONGLETS = 10;
    private List<Journee> journeesAffichees = List.of();
    private int premierOnglet = 0;

    @FXML
    public void initialize() {
        Utilisateur u = SessionManager.getUtilisateurConnecte();
        if (u == null) {
            SceneManager.naviguerVers("login.fxml", "Connexion");
            return;
        }
        if (u.getRole() == Role.PILOTE) {
            /* Le pilote n'a pas accès au planning donc on le redirige vers le classement général */ 
            SceneManager.naviguerVers("classement.fxml", "Classement général");
            return;
        }
        peutModifier = u.getRole() == Role.ADMINISTRATEUR || u.getRole() == Role.RESPONSABLE_EPREUVE;
        if (!peutModifier) {
            masquer(boutonNouvelleJournee, boutonNouvelAtelier);
        }
        /* Nbr d'onglets visibles à partir de la largeur dispo */
        ongletsJournees.widthProperty().addListener((obs, ancien, nouveau) -> afficherOnglets());
        rafraichir();
    }

    private void rafraichir() {
        try {
            List<Journee> journees = planningService.listerJournees();
            if (journeeSelectionneeId == 0 || journees.stream().noneMatch(j -> j.getId() == journeeSelectionneeId)) {
                journeeSelectionneeId = journees.isEmpty() ? 0 : journees.get(0).getId();
            }
            construireOnglets(journees);
            construireContenuJournee(journees);
            construirePanneauEpreuves();
        } catch (SQLException e) {
            erreur("Erreur de chargement : " + MessageErreurUtil.traduire(e));
        }
    }

    /* onglets des journées */

    private void construireOnglets(List<Journee> journees) {
        journeesAffichees = journees;

        int idx = indexJourneeSelectionnee();
        int n = nombreOngletsVisibles();
        if (idx >= 0 && n > 0) {
            if (idx < premierOnglet) premierOnglet = idx;
            else if (idx >= premierOnglet + n) premierOnglet = idx - n + 1;
        }
        afficherOnglets();
    }

    private int indexJourneeSelectionnee() {
        for (int i = 0; i < journeesAffichees.size(); i++) {
            if (journeesAffichees.get(i).getId() == journeeSelectionneeId) return i;
        }
        return -1;
    }

    /** Au plus 7 onglets, moins si fenetre réduite */
    private int nombreOngletsVisibles() {
        double largeur = ongletsJournees.getWidth();
        if (largeur <= 0) return MAX_ONGLETS;
        int n = (int) Math.floor((largeur + ECART_ONGLETS) / (LARGEUR_MIN_ONGLET + ECART_ONGLETS));
        return Math.max(1, Math.min(MAX_ONGLETS, n));
    }

    private void afficherOnglets() {
        ongletsJournees.getChildren().clear();
        int total = journeesAffichees.size();
        int n = nombreOngletsVisibles();
        premierOnglet = Math.max(0, Math.min(premierOnglet, Math.max(0, total - n)));

        double largeur = ongletsJournees.getWidth();
        double largeurOnglet = largeur > 0
                ? (largeur - (n - 1) * ECART_ONGLETS) / n
                : LARGEUR_MIN_ONGLET;

        ToggleGroup groupe = new ToggleGroup();
        int fin = Math.min(total, premierOnglet + n);
        for (int i = premierOnglet; i < fin; i++) {
            Journee j = journeesAffichees.get(i);
            String texte = j.getNom() + (j.getDateJournee() == null ? "" : "\n" + j.getDateFormatee());
            ToggleButton onglet = new ToggleButton(texte);
            onglet.getStyleClass().add("onglet-journee");
            onglet.setToggleGroup(groupe);
            onglet.setMinWidth(largeurOnglet);
            onglet.setPrefWidth(largeurOnglet);
            onglet.setMaxWidth(largeurOnglet);
            onglet.setSelected(j.getId() == journeeSelectionneeId);
            onglet.setOnAction(ev -> {
                journeeSelectionneeId = j.getId();
                rafraichir();
            });
            ongletsJournees.getChildren().add(onglet);
        }
        /* Empêche de désélectionner l'onglet actif en recliquant dessus */ 
        groupe.selectedToggleProperty().addListener((obs, ancien, nouveau) -> {
            if (nouveau == null && ancien != null) ancien.setSelected(true);
        });

        flecheGauche.setDisable(premierOnglet <= 0);
        flecheDroite.setDisable(premierOnglet + n >= total);
    }

    @FXML
    private void journeesPrecedentes() {
        premierOnglet--;
        afficherOnglets();
    }

    @FXML
    private void journeesSuivantes() {
        premierOnglet++;
        afficherOnglets();
    }

    /* contenu de la journée sélectionnée */

    private void construireContenuJournee(List<Journee> journees) throws SQLException {
        contenuJournee.getChildren().clear();
        Journee courante = journees.stream().filter(j -> j.getId() == journeeSelectionneeId).findFirst().orElse(null);

        if (courante == null) {
            actionsJournee.setVisible(false);
            actionsJournee.setManaged(false);
            Label vide = new Label(peutModifier
                    ? "Aucune journée pour le moment. Cliquez sur « + Nouvelle journée » pour commencer à organiser la compétition."
                    : "Le planning n'a pas encore été créé.");
            vide.setWrapText(true);
            vide.getStyleClass().add("etat-vide");
            contenuJournee.getChildren().add(vide);
            return;
        }

        actionsJournee.setVisible(true);
        actionsJournee.setManaged(true);
        labelJournee.setText(courante.getNom() + (courante.getDateJournee() == null ? "" : " · " + courante.getDateFormatee()));
        if (!peutModifier) {
            /* Lecture seule : on garde le titre et l'export PDF, on retire les boutons de modification */ 
            actionsJournee.getChildren().stream()
                    .filter(n -> n instanceof Button && n != boutonExportPdf)
                    .forEach(n -> masquer((Button) n));
        }

        List<Atelier> ateliers = planningService.listerAteliers(courante.getId());
        for (Creneau creneau : Creneau.values()) {
            List<Atelier> duCreneau = ateliers.stream().filter(a -> a.getCreneau() == creneau).toList();
            contenuJournee.getChildren().add(construireCreneau(creneau, duCreneau));
        }
    }

    private VBox construireCreneau(Creneau creneau, List<Atelier> ateliers) {
        VBox bloc = new VBox(10);

        Label pastille = new Label(creneau.getLibelle());
        pastille.getStyleClass().addAll("pastille-creneau", creneau == Creneau.MATIN ? "pastille-matin" : "pastille-apres-midi");
        String compte = ateliers.isEmpty() ? "aucun atelier" : ateliers.size() + (ateliers.size() > 1 ? " ateliers" : " atelier");
        Label info = new Label(compte);
        info.setStyle("-fx-text-fill:#566779;");
        HBox entete = new HBox(12, pastille, info);
        entete.setAlignment(Pos.CENTER_LEFT);
        bloc.getChildren().add(entete);

        if (ateliers.isEmpty()) {
            Label vide = new Label("Aucun atelier sur ce créneau.");
            vide.getStyleClass().add("etat-vide");
            vide.setMaxWidth(Double.MAX_VALUE);
            bloc.getChildren().add(vide);
        }
        for (Atelier a : ateliers) {
            bloc.getChildren().add(construireCarteAtelier(a));
        }
        return bloc;
    }

    private VBox construireCarteAtelier(Atelier a) {
        VBox carte = new VBox(10);
        carte.getStyleClass().add("carte-atelier");

        Label nom = new Label(a.getNom());
        nom.getStyleClass().add("sous-titre");
        nom.setWrapText(true);

        StringBuilder meta = new StringBuilder();
        ajouterMeta(meta, a.getPlageHoraire());
        ajouterMeta(meta, a.getLieu());
        if (a.getResponsable() != null && !a.getResponsable().isBlank()) ajouterMeta(meta, "Resp. " + a.getResponsable());
        Label detail = new Label(meta.toString());
        detail.setStyle("-fx-text-fill:#566779; -fx-font-size:12px;");
        detail.setWrapText(true);

        VBox titres = new VBox(4, nom, detail);
        if (meta.length() == 0) titres.getChildren().remove(detail);
        HBox.setHgrow(titres, Priority.ALWAYS);

        HBox entete = new HBox(10, titres);
        entete.setAlignment(Pos.TOP_LEFT);
        if (peutModifier) {
            Button modifier = new Button("Modifier");
            modifier.getStyleClass().add("bouton-secondaire");
            modifier.setOnAction(ev -> modifierAtelier(a));
            Button supprimer = new Button("Supprimer");
            supprimer.getStyleClass().add("bouton-danger");
            supprimer.setOnAction(ev -> supprimerAtelier(a));
            entete.getChildren().addAll(modifier, supprimer);
        }
        carte.getChildren().add(entete);

        if (a.getEpreuves().isEmpty()) {
            Label vide = new Label("Aucune épreuve dans cet atelier.");
            vide.setStyle("-fx-text-fill:#7f8c8d; -fx-font-size:12px;");
            carte.getChildren().add(vide);
        } else {
            VBox lignes = new VBox(6);
            int n = 1;
            for (Epreuve e : a.getEpreuves()) {
                Label numero = new Label(String.valueOf(n++));
                numero.getStyleClass().add("pastille-numero");
                Label libelle = new Label(e.getNom());
                HBox ligne = new HBox(10, numero, libelle);
                ligne.setAlignment(Pos.CENTER_LEFT);
                ligne.getStyleClass().add("ligne-epreuve");
                lignes.getChildren().add(ligne);
            }
            carte.getChildren().add(lignes);
        }
        return carte;
    }

    private void ajouterMeta(StringBuilder sb, String texte) {
        if (texte == null || texte.isBlank()) return;
        if (sb.length() > 0) sb.append("   ·   ");
        sb.append(texte);
    }

    /* panneau "épreuves à placer" */ 

    private void construirePanneauEpreuves() throws SQLException {
        List<Epreuve> libres = planningService.listerEpreuvesNonAffectees();
        listeNonAffectees.setItems(FXCollections.observableArrayList(libres));
        listeNonAffectees.setPlaceholder(new Label("Toutes les épreuves sont placées."));
        int total = planningService.compterEpreuvesActives();
        labelResume.setText(total + (total > 1 ? " épreuves actives" : " épreuve active") + " · " + libres.size() + " à placer");
    }

    /* actions : journées */

    @FXML
    private void nouvelleJournee() {
        Optional<Journee> saisie = demanderJournee(null);
        saisie.ifPresent(j -> {
            try {
                planningService.creerJournee(j);
                journeeSelectionneeId = j.getId();
                rafraichir();
            } catch (Exception e) {
                erreur(MessageErreurUtil.traduire(e));
            }
        });
    }

    @FXML
    private void modifierJournee() {
        try {
            Journee courante = planningService.listerJournees().stream()
                    .filter(j -> j.getId() == journeeSelectionneeId).findFirst().orElse(null);
            if (courante == null) return;
            demanderJournee(courante).ifPresent(j -> {
                try {
                    planningService.mettreAJourJournee(j);
                    rafraichir();
                } catch (Exception e) {
                    erreur(MessageErreurUtil.traduire(e));
                }
            });
        } catch (SQLException e) {
            erreur(MessageErreurUtil.traduire(e));
        }
    }

    @FXML
    private void supprimerJournee() {
        if (journeeSelectionneeId == 0) return;
        try {
            int nbAteliers = planningService.compterAteliers(journeeSelectionneeId);
            String message = nbAteliers == 0
                    ? "Supprimer cette journée ?"
                    : "Supprimer cette journée et ses " + nbAteliers + " atelier(s) ?\nLes épreuves ne sont pas supprimées : elles redeviendront « à placer ».";
            Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.YES, ButtonType.NO);
            confirmation.showAndWait().ifPresent(rep -> {
                if (rep == ButtonType.YES) {
                    try {
                        planningService.supprimerJournee(journeeSelectionneeId);
                        journeeSelectionneeId = 0;
                        rafraichir();
                    } catch (SQLException e) {
                        erreur("Erreur de suppression : " + MessageErreurUtil.traduire(e));
                    }
                }
            });
        } catch (SQLException e) {
            erreur(MessageErreurUtil.traduire(e));
        }
    }

    /** Petite boîte de dialogue : nom + date. Renvoie la journée saisie (ou vide si annulé). */
    private Optional<Journee> demanderJournee(Journee existante) {
        Dialog<ButtonType> dialogue = new Dialog<>();
        dialogue.setTitle(existante == null ? "Nouvelle journée" : "Modifier la journée");
        dialogue.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialogue.getDialogPane().getStylesheets().add(getClass().getResource("/com/pps/parapente/view/style.css").toExternalForm());

        TextField nom = new TextField(existante != null ? existante.getNom() : "Journée " + (journeeSuivante()));
        DatePicker date = new DatePicker(existante != null ? existante.getDateJournee() : null);
        date.setPromptText("jj/mm/aaaa (facultatif)");

        GridPane grille = new GridPane();
        grille.setHgap(10);
        grille.setVgap(10);
        grille.setPadding(new Insets(16));
        grille.addRow(0, new Label("Nom *"), nom);
        grille.addRow(1, new Label("Date"), date);
        dialogue.getDialogPane().setContent(grille);

        Optional<ButtonType> rep = dialogue.showAndWait();
        if (rep.isEmpty() || rep.get() != ButtonType.OK) return Optional.empty();

        Journee j = existante != null ? existante : new Journee();
        j.setNom(nom.getText());
        LocalDate d = date.getValue();
        j.setDateJournee(d);
        return Optional.of(j);
    }

    private int journeeSuivante() {
        try {
            return planningService.listerJournees().size() + 1;
        } catch (SQLException e) {
            return 1;
        }
    }

    /* action : export PDF de la journée */ 

    @FXML
    private void exporterPdf() {
        Journee courante;
        List<Atelier> ateliers;
        try {
            courante = planningService.listerJournees().stream()
                    .filter(j -> j.getId() == journeeSelectionneeId).findFirst().orElse(null);
            if (courante == null) return;
            ateliers = planningService.listerAteliers(courante.getId());
        } catch (SQLException e) {
            erreur(MessageErreurUtil.traduire(e));
            return;
        }

        FileChooser choix = new FileChooser();
        choix.setTitle("Exporter « " + courante.getNom() + " » en PDF");
        choix.getExtensionFilters().add(new FileChooser.ExtensionFilter("Document PDF (*.pdf)", "*.pdf"));
        choix.setInitialFileName(ExportPdfService.nomFichierParDefaut(courante));
        File dossier = dernierDossierExport != null ? dernierDossierExport
                : new File(System.getProperty("user.home"), "Documents");
        if (dossier.isDirectory()) choix.setInitialDirectory(dossier);

        File fichier = choix.showSaveDialog(SceneManager.getStagePrincipal());
        if (fichier == null) return;   // annulé
        if (!fichier.getName().toLowerCase().endsWith(".pdf")) {
            fichier = new File(fichier.getParentFile(), fichier.getName() + ".pdf");
        }

        try {
            exportPdfService.exporterJournee(courante, ateliers, fichier.toPath());
        } catch (IOException e) {
            erreur("Le PDF n'a pas pu être enregistré. Vérifiez qu'il n'est pas déjà ouvert dans un autre logiciel "
                    + "et que vous avez le droit d'écrire dans ce dossier, puis réessayez.");
            return;
        }
        dernierDossierExport = fichier.getParentFile();
        proposerOuverture(fichier);
    }

    /** Confirme l'export et propose d'ouvrir le PDF avec le lecteur par défaut */
    private void proposerOuverture(File fichier) {
        ButtonType ouvrir = new ButtonType("Ouvrir le PDF", ButtonBar.ButtonData.OK_DONE);
        ButtonType fermer = new ButtonType("Fermer", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert info = new Alert(Alert.AlertType.INFORMATION, "Le planning a été enregistré :\n" + fichier.getAbsolutePath(), ouvrir, fermer);
        info.setTitle("Export PDF");
        info.setHeaderText("Export terminé");
        info.showAndWait().filter(rep -> rep == ouvrir).ifPresent(rep -> {
            /* Ouverture hors du thread JavaFX */
            new Thread(() -> {
                try {
                    if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                        Desktop.getDesktop().open(fichier);
                        return;
                    }
                } catch (IOException | RuntimeException ignore) {
                    /* pas de lecteur PDF associé : message ci-dessous */
                }
                javafx.application.Platform.runLater(() -> erreur(
                        "Impossible d'ouvrir le PDF automatiquement. Il se trouve ici :\n" + fichier.getAbsolutePath()));
            }, "ouverture-pdf").start();
        });
    }

    /* actions : ateliers */

    @FXML
    private void nouvelAtelier() {
        try {
            if (planningService.listerJournees().isEmpty()) {
                new Alert(Alert.AlertType.INFORMATION, "Créez d'abord une journée : un atelier doit être rattaché à une journée.").showAndWait();
                return;
            }
        } catch (SQLException e) {
            erreur(MessageErreurUtil.traduire(e));
            return;
        }
        Integer journeeId = journeeSelectionneeId == 0 ? null : journeeSelectionneeId;
        AtelierEditController c = SceneManager.ouvrirDialogue("atelier_edit.fxml", "Nouvel atelier",
                (AtelierEditController ctrl) -> ctrl.preparer(null, journeeId));
        apresEdition(c);
    }

    private void modifierAtelier(Atelier a) {
        AtelierEditController c = SceneManager.ouvrirDialogue("atelier_edit.fxml", "Modifier l'atelier",
                (AtelierEditController ctrl) -> ctrl.preparer(a, null));
        apresEdition(c);
    }

    private void apresEdition(AtelierEditController c) {
        if (c != null && c.isEnregistre()) rafraichir();
    }

    private void supprimerAtelier(Atelier a) {
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION,
                "Supprimer l'atelier \"" + a.getNom() + "\" ?\nSes épreuves ne sont pas supprimées : elles redeviendront « à placer ».",
                ButtonType.YES, ButtonType.NO);
        confirmation.showAndWait().ifPresent(rep -> {
            if (rep == ButtonType.YES) {
                try {
                    planningService.supprimerAtelier(a.getId());
                    rafraichir();
                } catch (SQLException e) {
                    erreur("Erreur de suppression : " + MessageErreurUtil.traduire(e));
                }
            }
        });
    }

    /* action : synchronisation du planning avec la base en ligne */

    @FXML
    private void actualiser() {
        SyncConfig config = SyncConfig.charger();
        if (!config.estConfigure()) {
            rafraichir();
            labelSynchro.setText("Planning de cet ordinateur affiché : la base en ligne n'est pas configurée.");
            return;
        }
        boolean envoyer = peutModifier;
        boutonActualiser.setDisable(true);
        labelSynchro.setText(envoyer ? "Synchronisation du planning avec la base en ligne…" : "Réception du planning en ligne…");
        Thread tache = new Thread(() -> {
            String message;
            boolean echec = false;
            try {
                RapportSync rapport = new SyncService(config).actualiserPlanning(envoyer);
                message = resumePlanning(rapport, envoyer);
            } catch (Exception e) {
                echec = true;
                message = "Base en ligne non consultée (" + MessageErreurUtil.traduire(e).trim()
                        + ") : affichage du planning de cet ordinateur."
                        + (envoyer ? " Vos modifications seront envoyées au prochain « Actualiser »." : "");
            }
            String texte = message;
            boolean enErreur = echec;
            Platform.runLater(() -> {
                boutonActualiser.setDisable(false);
                rafraichir();
                labelSynchro.setText(texte);
                labelSynchro.setStyle(enErreur
                        ? "-fx-text-fill:#c0392b; -fx-font-size:12px;"
                        : "-fx-text-fill:#566779; -fx-font-size:12px;");
            });
        }, "planning-en-ligne");
        tache.setDaemon(true);
        tache.start();
    }

    /** exemple : "Planning synchronisé (13/12/2026 15:40) : 2 reçus, 5 envoyés, 1 supprimé (journées + ateliers)." */
    private static String resumePlanning(RapportSync r, boolean envoie) {
        List<String> morceaux = new java.util.ArrayList<>();
        morceaux.add(nombre(r.planningRecu, "reçu", "reçus"));
        if (envoie) morceaux.add(nombre(r.planningEnvoye, "envoyé", "envoyés"));
        if (r.planningSupprime > 0) morceaux.add(nombre(r.planningSupprime, "supprimé", "supprimés"));
        String date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
        String texte = (envoie ? "Planning synchronisé (" : "Planning reçu (") + date + ") : "
                + String.join(", ", morceaux) + " (journées + ateliers).";
        if (r.avertissement != null && !r.avertissement.isBlank()) texte += "\n⚠ " + r.avertissement;
        return texte;
    }

    private static String nombre(int n, String singulier, String pluriel) {
        return n + " " + (n > 1 ? pluriel : singulier);
    }

    /* divers */ 

    @FXML
    private void retour() {
        SceneManager.naviguerVers("dashboard.fxml", "Tableau de bord");
    }

    private void masquer(Node... noeuds) {
        for (Node n : noeuds) {
            n.setVisible(false);
            n.setManaged(false);
        }
    }

    private void erreur(String message) {
        new Alert(Alert.AlertType.ERROR, message).showAndWait();
    }
}
