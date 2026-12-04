package com.pps.parapente.service;

import com.pps.parapente.dao.UtilisateurDAO;
import com.pps.parapente.model.Role;
import com.pps.parapente.model.Utilisateur;
import com.pps.parapente.sync.CompteDistant;
import com.pps.parapente.sync.ComptesSupabase;
import com.pps.parapente.sync.SourceComptesDistants;
import com.pps.parapente.util.SecuriteUtil;
import com.pps.parapente.util.SessionManager;

import java.sql.SQLException;
import java.util.Optional;
import java.util.function.Supplier;

public class AuthService {

    /** Issue d'une connexion avec chargement depuis la base en ligne */
    public enum StatutConnexion {
        CONNECTE,
        IDENTIFIANTS_INCORRECTS,
        /** Compte absent de cet ordinateur et base en ligne injoignable ou non configurée */
        COMPTE_A_CHARGER_HORS_LIGNE
    }

    private final UtilisateurDAO utilisateurDAO;
    private final Supplier<Optional<SourceComptesDistants>> source;

    public AuthService() {
        this(new UtilisateurDAO(), ComptesSupabase::depuisConfiguration);
    }

    AuthService(UtilisateurDAO utilisateurDAO, Supplier<Optional<SourceComptesDistants>> source) {
        this.utilisateurDAO = utilisateurDAO;
        this.source = source;
    }

    /**
     * Tente une connexion
     */
    public Optional<Utilisateur> seConnecter(String identifiant, String motDePasseClair) throws SQLException {
        Optional<Utilisateur> utilisateur = utilisateurDAO.trouverParIdentifiant(identifiant);
        if (utilisateur.isEmpty()) return Optional.empty();

        String hache = SecuriteUtil.hacher(motDePasseClair);
        if (!hache.equals(utilisateur.get().getMotDePasseHache())) return Optional.empty();

        SessionManager.connecter(utilisateur.get());
        return utilisateur;
    }

    /**
     * Connexion depuis l'écran de connexion
     */
    public StatutConnexion connecterAvecChargement(String identifiant, String motDePasseClair) throws SQLException {
        if (utilisateurDAO.existe(identifiant)) {
            return seConnecter(identifiant, motDePasseClair).isPresent()
                    ? StatutConnexion.CONNECTE : StatutConnexion.IDENTIFIANTS_INCORRECTS;
        }

        Optional<SourceComptesDistants> distante = source.get();
        if (distante.isEmpty()) return StatutConnexion.COMPTE_A_CHARGER_HORS_LIGNE;

        Optional<CompteDistant> compte;
        try {
            compte = distante.get().trouver(identifiant);
        } catch (Exception e) {
            return StatutConnexion.COMPTE_A_CHARGER_HORS_LIGNE;
        }
        if (compte.isEmpty() || !compte.get().isActif()) return StatutConnexion.IDENTIFIANTS_INCORRECTS;

        CompteDistant c = compte.get();
        Role role = VerificationComptesService.roleConnu(c.getRole());
        if (role == null || !SecuriteUtil.hacher(motDePasseClair).equals(c.getMotDePasseHache())) {
            return StatutConnexion.IDENTIFIANTS_INCORRECTS;
        }

        utilisateurDAO.creerDepuisEnLigne(c.getIdentifiant(), c.getMotDePasseHache(), role, true, c.getMajLe());
        return seConnecter(c.getIdentifiant(), motDePasseClair).isPresent()
                ? StatutConnexion.CONNECTE : StatutConnexion.IDENTIFIANTS_INCORRECTS;
    }

    public void seDeconnecter() {
        SessionManager.deconnecter();
    }
}
