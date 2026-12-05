package com.pps.parapente.service;

import com.pps.parapente.dao.ResultatDAO;
import com.pps.parapente.dao.UtilisateurDAO;
import com.pps.parapente.sync.RapportSync;
import com.pps.parapente.sync.SyncConfig;
import com.pps.parapente.sync.SyncService;
import com.pps.parapente.util.MessageErreurUtil;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.function.Supplier;

/**
 * Bandeau de synchronisation
 */
public class RappelSynchroService {

    /** Couleur du bandeau */
    public enum Etat {
        /** Rien à envoyer */
        A_JOUR,
        /** Au moins un élément n'a pas encore été envoyé */
        A_ENVOYER
    }

    /** État affiché : couleur, texte et possibilité de synchroniser */
    public static final class Bandeau {
        private final Etat etat;
        private final boolean configure;
        private final String message;

        Bandeau(Etat etat, boolean configure, String message) {
            this.etat = etat;
            this.configure = configure;
            this.message = message;
        }

        public Etat getEtat() { return etat; }
        /** Faux si l'URL ou la clé Supabase manque : le bouton de synchronisation est alors inutile */
        public boolean isConfigure() { return configure; }
        public String getMessage() { return message; }
    }

    /** Issue d'une synchronisation rapide */
    public static final class Resultat {
        private final boolean reussi;
        private final String message;

        Resultat(boolean reussi, String message) {
            this.reussi = reussi;
            this.message = message;
        }

        public boolean isReussi() { return reussi; }
        public String getMessage() { return message; }
    }

    /** Textes propres à un écran */
    static final class Libelles {
        /** "score", "compte" */
        final String nom;
        /** "Synchroniser les scores" */
        final String texteBouton;
        /** Vrai si la synchronisation reçoit aussi des éléments */
        final boolean recoit;
        /** Le pourquoi un élément peut rester en attente après une synchronisation réussie */
        final String causeRestants;

        Libelles(String nom, String texteBouton, boolean recoit, String causeRestants) {
            this.nom = nom;
            this.texteBouton = texteBouton;
            this.recoit = recoit;
            this.causeRestants = causeRestants;
        }
    }

    static final Libelles SCORES = new Libelles("score", "Synchroniser les scores", true,
            "son pilote ou son épreuve n'est pas encore dans la base en ligne. Une synchronisation complète "
                    + "(écran « Synchronisation en ligne », par un administrateur ou le responsable de l'épreuve) "
                    + "est nécessaire.");

    static final Libelles COMPTES = new Libelles("compte", "Envoyer les comptes", false, null);

    @FunctionalInterface
    interface Compteur {
        int compter() throws SQLException;
    }

    @FunctionalInterface
    interface Synchronisation {
        RapportSync lancer(SyncConfig config) throws Exception;
    }

    private final Libelles libelles;
    private final Compteur compteur;
    private final Supplier<SyncConfig> configuration;
    private final Synchronisation synchronisation;

    /** Saisie des résultats : reçoit les scores des autres ordinateurs puis envoie ceux d'ici */
    public static RappelSynchroService pourScores() {
        return new RappelSynchroService(SCORES, new ResultatDAO()::compterAEnvoyer, SyncConfig::charger,
                config -> new SyncService(config).synchroniserScores());
    }

    /** Gestion des comptes : envoie les comptes créés ou modifiés */
    public static RappelSynchroService pourComptes() {
        return new RappelSynchroService(COMPTES, new UtilisateurDAO()::compterAEnvoyer, SyncConfig::charger,
                config -> new SyncService(config).envoyerComptesAEnvoyer());
    }

    RappelSynchroService(Libelles libelles, Compteur compteur, Supplier<SyncConfig> configuration,
                         Synchronisation synchronisation) {
        this.libelles = libelles;
        this.compteur = compteur;
        this.configuration = configuration;
        this.synchronisation = synchronisation;
    }

    public String getTexteBouton() {
        return libelles.texteBouton;
    }

    /** État actuel du bandeau (lu dans la base locale) */
    public Bandeau etat() throws SQLException {
        int n = compteur.compter();
        boolean configure = estConfigure();
        if (n == 0) {
            return new Bandeau(Etat.A_JOUR, configure,
                    "Tous les " + libelles.nom + "s de cet ordinateur ont été envoyés.");
        }
        String suite = configure ? " vers la base en ligne."
                : " : synchronisation en ligne non configurée (écran « Synchronisation en ligne »).";
        return new Bandeau(Etat.A_ENVOYER, configure, enAttente(n, "n'a pas encore été envoyé",
                "n'ont pas encore été envoyés") + suite);
    }

    /**
     * Synchronisation
     */
    public Resultat synchroniser() {
        SyncConfig config;
        try {
            config = configuration.get();
        } catch (RuntimeException e) {
            return echec(e);
        }
        if (config == null || !config.estConfigure()) {
            return new Resultat(false, "Synchronisation impossible : l'adresse et la clé de la base en ligne ne sont "
                    + "pas configurées (écran « Synchronisation en ligne »).");
        }
        RapportSync rapport;
        try {
            rapport = synchronisation.lancer(config);
        } catch (Exception e) {
            return echec(e);
        }
        String bilan = bilan(rapport);
        if (rapport != null && rapport.avertissement != null && !rapport.avertissement.isBlank()) {
            bilan += " /!\\ " + rapport.avertissement;
        }
        // Comptes créés en local dont l'identifiant existe déjà en ligne = non envoyés
        if (rapport != null && !rapport.comptesEnConflit.isEmpty()) {
            return new Resultat(false, bilan + " " + SyncService.messageConflitComptes(rapport.comptesEnConflit));
        }
        int restants;
        try {
            restants = compteur.compter();
        } catch (SQLException e) {
            restants = 0;   // la synchronisation a réussi donc le bandeau relira le nombre exact
        }
        if (restants > 0) {
            String cause = libelles.causeRestants == null ? "réessayez la synchronisation." : libelles.causeRestants;
            return new Resultat(false, bilan + " " + enAttente(restants, "n'a pas pu être envoyé",
                    "n'ont pas pu être envoyés") + " : " + cause);
        }
        return new Resultat(true, bilan);
    }

    /** "Scores synchronisés (date) : 2 reçus, 1 envoyé." ou "Comptes envoyés (date) : 1 envoyé." */
    String bilan(RapportSync rapport) {
        boolean scores = libelles == SCORES;
        int recus = rapport == null ? 0 : (scores ? rapport.resultatsRecus : 0);
        int envoyes = rapport == null ? 0 : (scores ? rapport.resultatsEnvoyes : rapport.utilisateursEnvoyes);
        String nom = Character.toUpperCase(libelles.nom.charAt(0)) + libelles.nom.substring(1) + "s";
        String debut = nom + (libelles.recoit ? " synchronisés (" : " envoyés (")
                + LocalDateTime.now().format(SyncConfig.FORMAT_DATE) + ") : ";
        String reception = libelles.recoit ? recus + (recus > 1 ? " reçus, " : " reçu, ") : "";
        return debut + reception + envoyes + (envoyes > 1 ? " envoyés." : " envoyé.");
    }

    /** "1 score n'a pas …" / "3 scores n'ont pas …" */
    private String enAttente(int n, String singulier, String pluriel) {
        return n == 1 ? "1 " + libelles.nom + " " + singulier : n + " " + libelles.nom + "s " + pluriel;
    }

    private boolean estConfigure() {
        try {
            SyncConfig config = configuration.get();
            return config != null && config.estConfigure();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private Resultat echec(Throwable e) {
        String raison = MessageErreurUtil.traduire(e).trim();
        if (!raison.endsWith(".")) raison += ".";
        return new Resultat(false, "Échec de la synchronisation des " + libelles.nom + "s : " + raison
                + " Les " + libelles.nom + "s restent enregistrés sur cet ordinateur.");
    }
}
