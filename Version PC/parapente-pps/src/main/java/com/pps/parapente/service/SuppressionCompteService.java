package com.pps.parapente.service;

import com.pps.parapente.dao.UtilisateurDAO;
import com.pps.parapente.model.Utilisateur;
import com.pps.parapente.sync.ComptesSupabase;
import com.pps.parapente.sync.SourceComptesDistants;
import com.pps.parapente.util.MessageErreurUtil;

import java.sql.SQLException;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Suppression d'un compte depuis la gestion des comptes
 */
public class SuppressionCompteService {

    public enum Etat {
        /** Supprimé en ligne & sur cet ordinateur */
        SUPPRIME_PARTOUT,
        /** Synchronisation non configurée : supprimé sur cet ordinateur seulement */
        SUPPRIME_ICI,
        /** Base en ligne injoignable ou refus : rien supprimé */
        ECHEC_EN_LIGNE
    }

    public static final class Resultat {
        private final Etat etat;
        private final String message;

        Resultat(Etat etat, String message) {
            this.etat = etat;
            this.message = message;
        }

        public Etat getEtat() { return etat; }
        public String getMessage() { return message; }
    }

    private final UtilisateurDAO utilisateurDAO;
    private final Supplier<Optional<SourceComptesDistants>> source;

    public SuppressionCompteService() {
        this(new UtilisateurDAO(), ComptesSupabase::depuisConfiguration);
    }

    SuppressionCompteService(UtilisateurDAO utilisateurDAO, Supplier<Optional<SourceComptesDistants>> source) {
        this.utilisateurDAO = utilisateurDAO;
        this.source = source;
    }

    public Resultat supprimer(Utilisateur compte) throws SQLException {
        String identifiant = compte.getIdentifiant();
        if (VerificationComptesService.COMPTE_INVITE.equalsIgnoreCase(identifiant.trim())) {
            throw new IllegalArgumentException("Le compte invité ne peut pas être supprimé.");
        }
        Optional<SourceComptesDistants> distante = source.get();
        if (distante.isEmpty()) {
            utilisateurDAO.supprimer(compte.getId());
            return new Resultat(Etat.SUPPRIME_ICI, "Compte « " + identifiant + " » supprimé de cet ordinateur "
                    + "(synchronisation en ligne non configurée).");
        }
        try {
            distante.get().supprimer(identifiant);
        } catch (Exception e) {
            String raison = MessageErreurUtil.traduire(e).trim();
            if (!raison.endsWith(".")) raison += ".";
            return new Resultat(Etat.ECHEC_EN_LIGNE, "Compte « " + identifiant + " » non supprimé : "
                    + raison + " Une connexion à la base en ligne est nécessaire, sinon le "
                    + "compte serait recopié ici à sa prochaine connexion. Vous pouvez le désactiver en attendant.");
        }
        utilisateurDAO.supprimer(compte.getId());
        return new Resultat(Etat.SUPPRIME_PARTOUT, "Compte « " + identifiant + " » supprimé, en ligne et sur cet ordinateur.");
    }
}
