package com.pps.parapente.service;

import com.pps.parapente.dao.ResultatDAO;
import com.pps.parapente.dao.UtilisateurDAO;
import com.pps.parapente.sync.ComparaisonBase;
import com.pps.parapente.sync.SyncConfig;
import com.pps.parapente.util.MessageErreurUtil;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Indicateur d'état des données sous le bouton de déconnexion de l'accueil.
 *
 * - vert : rien à envoyer et rien de plus récent en ligne
 * 
 * - orange : des scores ou des comptes créés ou modifiés ici attendent d'être envoyés
 * 
 * - rouge : la base en ligne contient des données plus récentes que celles de cet ordinateur (comparaison faite à chaque arrivée sur l'accueil, voir ComparaisonBase)
 * 
 * - gris : état non vérifiable (synchronisation non configurée, base en ligne injoignable) et rien à envoyer
 *
 * Le rouge l'emporte sur l'orange : recevoir les données en retard passe avant l'envoi.
 */
public class EtatDonneesService {

    public enum Couleur { VERT, ORANGE, ROUGE, GRIS }

    /** Couleur, texte court du rectangle et détail affiché au survol */
    public static final class Etat {
        private final Couleur couleur;
        private final String texte;
        private final String detail;

        Etat(Couleur couleur, String texte, String detail) {
            this.couleur = couleur;
            this.texte = texte;
            this.detail = detail;
        }

        public Couleur getCouleur() { return couleur; }
        public String getTexte() { return texte; }
        public String getDetail() { return detail; }
    }

    @FunctionalInterface
    interface Compteur {
        int compter() throws SQLException;
    }

    /** Lignes en retard par table en ligne (et merci de ne pas faire d'appel à la BD en ligne dans les tests) */
    @FunctionalInterface
    interface Comparateur {
        Map<String, Integer> enRetardParTable(SyncConfig config) throws Exception;
    }

    private final Compteur scoresAEnvoyer;
    private final Compteur comptesAEnvoyer;
    private final Supplier<SyncConfig> configuration;
    private final Comparateur comparateur;

    public EtatDonneesService() {
        this(new ResultatDAO()::compterAEnvoyer, new UtilisateurDAO()::compterAEnvoyer, SyncConfig::charger,
                config -> new ComparaisonBase(config).comparer().getParTable());
    }

    EtatDonneesService(Compteur scoresAEnvoyer, Compteur comptesAEnvoyer, Supplier<SyncConfig> configuration,
                       Comparateur comparateur) {
        this.scoresAEnvoyer = scoresAEnvoyer;
        this.comptesAEnvoyer = comptesAEnvoyer;
        this.configuration = configuration;
        this.comparateur = comparateur;
    }

    /** Calcule l'état et peut interroger la base en ligne */
    public Etat evaluer() {
        int scores;
        int comptes;
        try {
            scores = scoresAEnvoyer.compter();
            comptes = comptesAEnvoyer.compter();
        } catch (SQLException e) {
            return new Etat(Couleur.GRIS, "État des données inconnu",
                    "Lecture de la base locale impossible : " + MessageErreurUtil.traduire(e));
        }
        String attente = enAttente(scores, comptes);

        SyncConfig config;
        try {
            config = configuration.get();
        } catch (RuntimeException e) {
            config = null;
        }
        if (config == null || !config.estConfigure()) {
            String detail = "Synchronisation en ligne non configurée : impossible de comparer avec la base en ligne.";
            return attente == null
                    ? new Etat(Couleur.GRIS, "Synchronisation non configurée", detail)
                    : new Etat(Couleur.ORANGE, "Données en attente d'envoi", attente + "\n" + detail);
        }

        Map<String, Integer> enRetard;
        try {
            enRetard = comparateur.enRetardParTable(config);
        } catch (Exception e) {
            String detail = "Base en ligne non vérifiée : " + MessageErreurUtil.traduire(e);
            return attente == null
                    ? new Etat(Couleur.GRIS, "Données non vérifiées", detail)
                    : new Etat(Couleur.ORANGE, "Données en attente d'envoi", attente + "\n" + detail);
        }

        int total = enRetard.values().stream().mapToInt(Integer::intValue).sum();
        if (total > 0) {
            String detail = (total == 1 ? "1 modification en ligne n'est pas encore sur cet ordinateur"
                    : total + " modifications en ligne ne sont pas encore sur cet ordinateur")
                    + " (" + detailParTable(enRetard) + ").\n"
                    + "Déconnectez-vous puis reconnectez-vous pour les charger.";
            if (attente != null) detail += "\n" + attente;
            return new Etat(Couleur.ROUGE, "Données en retard", detail);
        }
        if (attente != null) {
            return new Etat(Couleur.ORANGE, "Données en attente d'envoi", attente
                    + "\nUtilisez le bouton de synchronisation de la saisie des résultats ou de la gestion des comptes.");
        }
        return new Etat(Couleur.VERT, "Données à jour",
                "Rien à envoyer, et rien de plus récent dans la base en ligne.");
    }

    /** "2 scores et 1 compte en attente d'envoi.", ou null s'il n'y a rien */
    static String enAttente(int scores, int comptes) {
        List<String> parties = new ArrayList<>();
        if (scores > 0) parties.add(scores + (scores > 1 ? " scores" : " score"));
        if (comptes > 0) parties.add(comptes + (comptes > 1 ? " comptes" : " compte"));
        if (parties.isEmpty()) return null;
        return String.join(" et ", parties) + " en attente d'envoi.";
    }

    /** "pilotes : 2, résultats : 3" */
    private static String detailParTable(Map<String, Integer> enRetard) {
        List<String> parties = new ArrayList<>();
        enRetard.forEach((table, n) -> { if (n > 0) parties.add(table + " : " + n); });
        return String.join(", ", parties);
    }
}
