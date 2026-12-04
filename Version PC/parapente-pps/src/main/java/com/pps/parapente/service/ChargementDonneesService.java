package com.pps.parapente.service;

import com.pps.parapente.sync.RapportSync;
import com.pps.parapente.sync.SyncConfig;
import com.pps.parapente.sync.SyncService;
import com.pps.parapente.util.MessageErreurUtil;

import java.time.LocalDateTime;
import java.util.function.Supplier;

/**
 * Chargement des données de la base en ligne juste après une connexion réussie
 */
public class ChargementDonneesService {

    static final String MESSAGE_ECHEC = "Les données n'ont pas pu être récupérées depuis la base en ligne (%s). "
            + "Vous travaillez avec les données de cet ordinateur, elles seront rechargées à la prochaine connexion.";

    public enum Etat {
        /** Données de la base en ligne fusionnées dans la base locale */
        CHARGE,
        /** Synchronisation non configurée : rien à charger */
        NON_CONFIGURE,
        /** Base en ligne injoignable ou erreur : base locale inchangée */
        ECHEC
    }

    public static final class Resultat {
        private final Etat etat;
        private final String message;
        private final RapportSync rapport;

        Resultat(Etat etat, String message, RapportSync rapport) {
            this.etat = etat;
            this.message = message == null ? "" : message;
            this.rapport = rapport;
        }

        public Etat getEtat() { return etat; }
        /** Message à afficher, vide si rien à signaler */
        public String getMessage() { return message; }
        /** Détail de ce qui a été reçu, null si rien n'a été chargé */
        public RapportSync getRapport() { return rapport; }
    }

    /** Récupération en ligne (merci de ne pas faire de vrai récupération en ligne dans les tests) */
    @FunctionalInterface
    interface Recuperation {
        RapportSync recevoir(SyncConfig config) throws Exception;
    }

    private final Supplier<SyncConfig> configuration;
    private final Recuperation recuperation;

    public ChargementDonneesService() {
        this(SyncConfig::charger, config -> new SyncService(config).recevoirNouveautes());
    }

    ChargementDonneesService(Supplier<SyncConfig> configuration, Recuperation recuperation) {
        this.configuration = configuration;
        this.recuperation = recuperation;
    }

    /** Lance le chargement */
    public Resultat charger() {
        SyncConfig config;
        try {
            config = configuration.get();
        } catch (RuntimeException e) {
            return new Resultat(Etat.ECHEC, String.format(MESSAGE_ECHEC, raison(e)), null);
        }
        if (config == null || !config.estConfigure()) {
            return new Resultat(Etat.NON_CONFIGURE, "", null);
        }
        RapportSync rapport;
        try {
            rapport = recuperation.recevoir(config);
        } catch (Exception e) {
            return new Resultat(Etat.ECHEC, String.format(MESSAGE_ECHEC, raison(e)), null);
        }
        try {
            config.setDerniereSync(LocalDateTime.now().format(SyncConfig.FORMAT_DATE));
            config.sauvegarder();
        } catch (Exception ignoree) {
            // Date de dernière synchro non enregistrée : sans effet sur les données chargées
        }
        return new Resultat(Etat.CHARGE, "", rapport);
    }

    /** Raison lisible d'un echec */
    static String raison(Throwable e) {
        String texte = MessageErreurUtil.traduire(e).trim();
        while (texte.endsWith(".")) texte = texte.substring(0, texte.length() - 1);
        return texte;
    }
}
