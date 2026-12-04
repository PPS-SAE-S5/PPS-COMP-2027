package com.pps.parapente.service;

import com.pps.parapente.dao.UtilisateurDAO;
import com.pps.parapente.model.Role;
import com.pps.parapente.model.Utilisateur;
import com.pps.parapente.sync.ComptesSupabase;
import com.pps.parapente.sync.SourceComptesDistants;
import com.pps.parapente.util.MessageErreurUtil;
import com.pps.parapente.util.SecuriteUtil;

import java.sql.SQLException;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Création d'un compte depuis la gestion des comptes
 */
public class CreationCompteService {

    public enum Etat {
        /** Compte créé en local, à envoyer */
        CREE,
        /** Identifiant déjà utilisé, en local ou en ligne */
        IDENTIFIANT_PRIS,
        /** Base en ligne injoignable : création refusée */
        HORS_LIGNE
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

    public CreationCompteService() {
        this(new UtilisateurDAO(), ComptesSupabase::depuisConfiguration);
    }

    CreationCompteService(UtilisateurDAO utilisateurDAO, Supplier<Optional<SourceComptesDistants>> source) {
        this.utilisateurDAO = utilisateurDAO;
        this.source = source;
    }

    /** Peut interroger la base en ligne */
    public Resultat creer(String identifiant, String motDePasseClair, Role role) throws SQLException {
        String id = identifiant.trim();
        // "Erwan" et "erwan" seraient deux comptes en base mais confondus par la synchronisation = refusé
        if (utilisateurDAO.existe(id)) {
            return new Resultat(Etat.IDENTIFIANT_PRIS,
                    "Un compte avec cet identifiant existe déjà sur cet ordinateur (les majuscules/minuscules ne comptent pas).");
        }

        Optional<SourceComptesDistants> distante = source.get();
        if (distante.isPresent()) {
            boolean existeEnLigne;
            try {
                existeEnLigne = distante.get().existe(id);
            } catch (Exception e) {
                String raison = MessageErreurUtil.traduire(e).trim();
                if (!raison.endsWith(".")) raison += ".";
                return new Resultat(Etat.HORS_LIGNE, "Une connexion Internet est nécessaire pour créer un compte : "
                        + "l'identifiant doit être vérifié dans la base en ligne. " + raison);
            }
            if (existeEnLigne) {
                return new Resultat(Etat.IDENTIFIANT_PRIS, "Le compte « " + id + " » existe déjà dans la base en ligne "
                        + "(les majuscules/minuscules ne comptent pas). Choisissez un autre identifiant.");
            }
        }

        utilisateurDAO.creer(new Utilisateur(id, SecuriteUtil.hacher(motDePasseClair), role));
        return new Resultat(Etat.CREE, distante.isPresent()
                ? "Compte « " + id + " » créé. Envoyez-le en ligne avec le bouton du bandeau."
                : "Compte « " + id + " » créé sur cet ordinateur (synchronisation en ligne non configurée).");
    }
}
