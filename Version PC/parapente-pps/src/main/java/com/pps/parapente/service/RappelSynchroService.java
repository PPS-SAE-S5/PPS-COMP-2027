package com.pps.parapente.service;

import com.pps.parapente.dao.ResultatDAO;
import com.pps.parapente.sync.RapportSync;
import com.pps.parapente.sync.SyncConfig;
import com.pps.parapente.sync.SyncService;
import com.pps.parapente.util.MessageErreurUtil;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.function.Supplier;

/**
 * Bandeau de synchronisation de l'écran de saisie des résultats
 */
public class RappelSynchroService {

    /** Couleur du bandeau */
    public enum Etat {
        /** Rien à envoyer */
        A_JOUR,
        /** Au moins un score n'a pas encore été envoyé */
        A_ENVOYER
    }

    /** État affiché : couleur, texte et possibilité de synchroniser */
    public static final class Bandeau {
        private final Etat etat;
        private final int aEnvoyer;
        private final boolean configure;
        private final String message;

        Bandeau(Etat etat, int aEnvoyer, boolean configure, String message) {
            this.etat = etat;
            this.aEnvoyer = aEnvoyer;
            this.configure = configure;
            this.message = message;
        }

        public Etat getEtat() { return etat; }
        public int getAEnvoyer() { return aEnvoyer; }
        /** Faux si l'URL ou la clé Supabase manque : le bouton de synchronisation est alors inutile */
        public boolean isConfigure() { return configure; }
        public String getMessage() { return message; }
    }

    /** Issue d'une synchronisation des scores */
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

    @FunctionalInterface
    interface Compteur {
        int compter() throws SQLException;
    }

    @FunctionalInterface
    interface Synchronisation {
        RapportSync lancer(SyncConfig config) throws Exception;
    }

    private final Compteur compteur;
    private final Supplier<SyncConfig> configuration;
    private final Synchronisation synchronisation;

    public RappelSynchroService() {
        this(new ResultatDAO()::compterAEnvoyer, SyncConfig::charger,
                config -> new SyncService(config).synchroniserScores());
    }

    RappelSynchroService(Compteur compteur, Supplier<SyncConfig> configuration, Synchronisation synchronisation) {
        this.compteur = compteur;
        this.configuration = configuration;
        this.synchronisation = synchronisation;
    }

    /** État actuel du bandeau (lu dans la base locale) */
    public Bandeau etat() throws SQLException {
        int n = compteur.compter();
        boolean configure = estConfigure();
        if (n == 0) {
            return new Bandeau(Etat.A_JOUR, 0, configure, "Tous les scores de cet ordinateur ont été envoyés.");
        }
        String scores = n == 1 ? "1 score n'a pas encore été envoyé" : n + " scores n'ont pas encore été envoyés";
        String suite = configure ? " vers la base en ligne."
                : " : synchronisation en ligne non configurée (écran « Synchronisation en ligne »).";
        return new Bandeau(Etat.A_ENVOYER, n, configure, scores + suite);
    }

    /**
     * Synchronisation des scores
     */
    public Resultat synchroniserScores() {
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
        int restants;
        try {
            restants = compteur.compter();
        } catch (SQLException e) {
            restants = 0;   // la synchronisation a réussi donc le bandeau relira le nombre exact
        }
        if (restants > 0) {
            String scores = restants == 1 ? "1 score n'a pas pu être envoyé" : restants + " scores n'ont pas pu être envoyés";
            return new Resultat(false, bilan + " " + scores + " : son pilote ou son épreuve n'est pas encore dans la "
                    + "base en ligne. Une synchronisation complète (écran « Synchronisation en ligne », par un "
                    + "administrateur ou le responsable de l'épreuve) est nécessaire.");
        }
        return new Resultat(true, bilan);
    }

    /** "Scores synchronisés (date) : 2 reçus, 1 envoyé." */
    static String bilan(RapportSync rapport) {
        int recus = rapport == null ? 0 : rapport.resultatsRecus;
        int envoyes = rapport == null ? 0 : rapport.resultatsEnvoyes;
        return "Scores synchronisés (" + LocalDateTime.now().format(SyncConfig.FORMAT_DATE) + ") : "
                + recus + (recus > 1 ? " reçus, " : " reçu, ")
                + envoyes + (envoyes > 1 ? " envoyés." : " envoyé.");
    }

    private boolean estConfigure() {
        try {
            SyncConfig config = configuration.get();
            return config != null && config.estConfigure();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static Resultat echec(Throwable e) {
        String raison = MessageErreurUtil.traduire(e).trim();
        if (!raison.endsWith(".")) raison += ".";
        return new Resultat(false, "Échec de la synchronisation des scores : " + raison
                + " Les scores restent enregistrés sur cet ordinateur.");
    }
}
