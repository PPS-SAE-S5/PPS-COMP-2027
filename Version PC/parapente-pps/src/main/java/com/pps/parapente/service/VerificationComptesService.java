package com.pps.parapente.service;

import com.pps.parapente.dao.DatabaseManager;
import com.pps.parapente.dao.UtilisateurDAO;
import com.pps.parapente.dao.UtilisateurDAO.CompteLocal;
import com.pps.parapente.model.Role;
import com.pps.parapente.sync.CompteDistant;
import com.pps.parapente.sync.ComptesSupabase;
import com.pps.parapente.sync.SourceComptesDistants;
import com.pps.parapente.util.MessageErreurUtil;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Vérification de la table des comptes au démarrage pendant l'écran de chargement
 */
public class VerificationComptesService {

    public static final String COMPTE_INVITE = "invité";
    /** Hachage SHA-256 */
    static final String MOT_DE_PASSE_INVITE = "26767f9b3ea850a91cf7c1b4492b3969f269465c60f9ef3625059b2298cadb7e";
    /** Compte jamais supprimé comme dans la synchronisation */
    static final String COMPTE_ADMIN = "admin";

    static final String MESSAGE_HORS_LIGNE = "Comptes non vérifiés avec la base en ligne (%s). Seuls les comptes "
            + "déjà utilisés sur cet ordinateur peuvent se connecter ; une connexion Internet est nécessaire "
            + "pour charger un compte lors de sa première connexion.";
    static final String MESSAGE_NON_CONFIGURE = "Synchronisation en ligne non configurée : seuls les comptes "
            + "déjà présents sur cet ordinateur peuvent se connecter.";
    static final String MESSAGE_BASE_VIDE = "La table des comptes en ligne est vide : aucun compte local "
            + "n'a été supprimé.";

    public enum Etat {
        /** Table locale alignée sur la base en ligne */
        A_JOUR,
        /** Base en ligne injoignable (si pas d'Internet, Supabase en panne, délai dépassé) */
        HORS_LIGNE,
        /** URL ou clé Supabase absente */
        NON_CONFIGURE,
        /** Base en ligne lue mais sans aucun compte */
        BASE_EN_LIGNE_VIDE
    }

    /** Résultat affiché sur l'écran de connexion renvoyant un message vide si rien à signaler */
    public static final class Resultat {
        private final Etat etat;
        private final String message;
        private final int supprimes;
        private final int misAJour;

        Resultat(Etat etat, String message, int supprimes, int misAJour) {
            this.etat = etat;
            this.message = message == null ? "" : message;
            this.supprimes = supprimes;
            this.misAJour = misAJour;
        }

        public Etat getEtat() { return etat; }
        public String getMessage() { return message; }
        public int getSupprimes() { return supprimes; }
        public int getMisAJour() { return misAJour; }
    }

    /** Ce qu'il faut changer en local pour être à jour */
    static final class Plan {
        final List<CompteLocal> aSupprimer = new ArrayList<>();
        /** compte local → version en ligne plus récente */
        final Map<CompteLocal, CompteDistant> aMettreAJour = new HashMap<>();
    }

    private final UtilisateurDAO utilisateurDAO;
    private final Supplier<Optional<SourceComptesDistants>> source;

    public VerificationComptesService() {
        this(new UtilisateurDAO(), ComptesSupabase::depuisConfiguration);
    }

    VerificationComptesService(UtilisateurDAO utilisateurDAO, Supplier<Optional<SourceComptesDistants>> source) {
        this.utilisateurDAO = utilisateurDAO;
        this.source = source;
    }

    /**
     * Lance la vérification
     */
    public Resultat verifier(Consumer<String> etape) throws SQLException {
        etape.accept("Vérification du compte invité…");
        verifierCompteInvite();

        etape.accept("Connexion à la base en ligne…");
        Optional<SourceComptesDistants> distante = source.get();
        if (distante.isEmpty()) {
            return new Resultat(Etat.NON_CONFIGURE, MESSAGE_NON_CONFIGURE, 0, 0);
        }
        List<CompteDistant> comptesEnLigne;
        try {
            comptesEnLigne = distante.get().lister();
        } catch (Exception e) {
            // Cause réelle dans le message (délai dépassé, pas de réseau, refus de Supabase avec son code...)
            System.err.println("Vérification des comptes : lecture en ligne impossible");
            e.printStackTrace();
            return new Resultat(Etat.HORS_LIGNE, String.format(MESSAGE_HORS_LIGNE, raison(e)), 0, 0);
        }

        etape.accept("Comparaison des comptes avec la base en ligne…");
        if (comptesEnLigne.isEmpty()) {
            return new Resultat(Etat.BASE_EN_LIGNE_VIDE, MESSAGE_BASE_VIDE, 0, 0);
        }
        Plan plan = comparer(utilisateurDAO.listerPourVerification(), comptesEnLigne);
        if (plan.aSupprimer.isEmpty() && plan.aMettreAJour.isEmpty()) {
            return new Resultat(Etat.A_JOUR, "", 0, 0);
        }

        etape.accept("Mise à jour des comptes de cet ordinateur…");
        appliquer(plan);
        return new Resultat(Etat.A_JOUR, "", plan.aSupprimer.size(), plan.aMettreAJour.size());
    }

    /** Recrée le compte invité s'il a disparu de la base locale */
    void verifierCompteInvite() throws SQLException {
        if (!utilisateurDAO.existe(COMPTE_INVITE)) {
            utilisateurDAO.creerDepuisEnLigne(COMPTE_INVITE, MOT_DE_PASSE_INVITE, Role.PILOTE, true, null);
        }
    }

    /**
     * Compare les comptes locaux à ceux de la base en ligne
     */
    static Plan comparer(List<CompteLocal> locaux, List<CompteDistant> enLigne) {
        Map<String, CompteDistant> parIdentifiant = new HashMap<>();
        for (CompteDistant d : enLigne) parIdentifiant.put(cle(d.getIdentifiant()), d);

        Plan plan = new Plan();
        for (CompteLocal local : locaux) {
            // Compte créé en local et pas encore envoyé : ni supprimé (il est normal qu'il manque en ligne), ni remplacé
            // par un compte en ligne du même nom (conflit signalé à l'envoi)
            if (local.isACreer()) continue;
            String cle = cle(local.getIdentifiant());
            CompteDistant distant = parIdentifiant.get(cle);
            if (distant == null) {
                if (!estProtege(cle)) plan.aSupprimer.add(local);
            } else if (estPlusRecent(distant, local) && roleConnu(distant.getRole()) != null) {
                plan.aMettreAJour.put(local, distant);
            }
        }
        return plan;
    }

    /** Suppressions et mises à jour dans une seule transaction : all or nothing */
    private void appliquer(Plan plan) throws SQLException {
        Connection conn = connexion();
        boolean autoCommitInitial = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            for (CompteLocal c : plan.aSupprimer) utilisateurDAO.supprimer(c.getId());
            for (Map.Entry<CompteLocal, CompteDistant> e : plan.aMettreAJour.entrySet()) {
                CompteDistant d = e.getValue();
                utilisateurDAO.mettreAJourDepuisEnLigne(e.getKey().getId(), d.getMotDePasseHache(),
                        roleConnu(d.getRole()), d.isActif(), d.getMajLe());
            }
            conn.commit();
        } catch (SQLException | RuntimeException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(autoCommitInitial);
        }
    }

    /** Raison lisible d'un échec de lecture en ligne */
    static String raison(Throwable e) {
        String texte = MessageErreurUtil.traduire(e).trim();
        while (texte.endsWith(".")) texte = texte.substring(0, texte.length() - 1);
        return texte;
    }

    /** Connexion à la base locale */
    Connection connexion() throws SQLException {
        return DatabaseManager.getConnection();
    }

    private static boolean estProtege(String cle) {
        return cle.equals(cle(COMPTE_INVITE)) || cle.equals(COMPTE_ADMIN);
    }

    /** La version en ligne est plus récente si sa date est connue et postérieure à la date locale */
    private static boolean estPlusRecent(CompteDistant distant, CompteLocal local) {
        if (distant.getMajLe() == null) return false;
        return local.getMajLe() == null || distant.getMajLe().isAfter(local.getMajLe());
    }

    /** Rôle lu en ligne */
    static Role roleConnu(String role) {
        if (role == null) return null;
        try {
            return Role.valueOf(role.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static String cle(String identifiant) {
        return identifiant == null ? "" : identifiant.trim().toLowerCase(Locale.ROOT);
    }
}
