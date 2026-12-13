package com.pps.parapente.sync;

import com.pps.parapente.dao.DatabaseManager;
import com.pps.parapente.model.Categorie;
import org.json.JSONArray;
import org.json.JSONObject;

import java.sql.*;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Synchronise la base locale (H2) avec la base Supabase (PostgreSQL), dans les deux sens.
 *
 * Principe : l'id local (auto-incrémenté) recommence à 1 sur chaque appareil et ne peut donc
 * jamais servir à faire correspondre les lignes entre appareils. On utilise à la place :
 *  - pour les pilotes : le numéro de licence (déjà unique dans l'application)
 *  - pour les épreuves : un identifiant "uuid" généré automatiquement par la base
 *  - pour les inscriptions et les résultats : le couple (pilote, épreuve), déjà unique
 * Les variables et barèmes d'une épreuve sont remplacés en bloc à chaque synchronisation
 * (même logique que la modification d'une épreuve dans l'application : on efface puis on réécrit).
 *
 */
public class SyncService {

    private final SupabaseClient client;

    /** Vrai pendant une réception "miroir" : les données distantes écrasent les locales,
     *  sans comparer les dates de modification. */
    private boolean ecraser = false;

    public SyncService(SyncConfig config) {
        if (!config.estConfigure()) {
            throw new IllegalStateException("La synchronisation Supabase n'est pas configurée (URL et clé nécessaires).");
        }
        this.client = new SupabaseClient(config.getUrl(), config.getCleAnon());
    }

    /**
     * Synchronisation rapide des scores depuis l'écran de saisie :
     * 1. reçoit les scores envoyés par les autres ordinateurs,
     * 2. envoie les scores saisis ou modifiés ici et pas encore envoyés.
     */
    public RapportSync synchroniserScores() throws Exception {
        RapportSync rapport = new RapportSync();
        Connection conn = DatabaseManager.getConnection();
        boolean autoCommitInitial = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            ecraser = false;
            tirerResultats(conn, rapport);
            tirerHistoriqueSecurise(conn, rapport);
            completerIdsSupabase(conn);
            pousserResultats(conn, rapport, true);
            pousserHistoriqueSecurise(conn, rapport);
            conn.commit();
        } catch (Exception e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(autoCommitInitial);
        }
        return rapport;
    }

    /** Réception des lignes de l'historique des points écrites sur les autres appareils (écran de l'historique). */
    public RapportSync recevoirHistorique() throws Exception {
        RapportSync rapport = new RapportSync();
        Connection conn = DatabaseManager.getConnection();
        boolean autoCommitInitial = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            tirerHistoriqueSecurise(conn, rapport);
            conn.commit();
        } catch (Exception e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(autoCommitInitial);
        }
        return rapport;
    }

    /**
     * Envoi rapide depuis la gestion des comptes
     */
    public RapportSync envoyerComptesAEnvoyer() throws Exception {
        RapportSync rapport = new RapportSync();
        Connection conn = DatabaseManager.getConnection();
        boolean autoCommitInitial = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            pousserUtilisateurs(conn, rapport, true);
            conn.commit();
        } catch (Exception e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(autoCommitInitial);
        }
        return rapport;
    }

    /** Vérifie que l'URL et la clé permettent bien d'accéder à la base distante. */
    public void testerConnexion() throws Exception {
        client.recuperer("pilotes", "id");
    }

    /** Lance une synchronisation complète : d'abord les nouveautés reçues, puis l'envoi des nôtres. */
    public RapportSync synchroniser() throws Exception {
        RapportSync rapport = new RapportSync();
        Connection conn = DatabaseManager.getConnection();
        boolean autoCommitInitial = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            tirerPilotes(conn, rapport);
            tirerEpreuves(conn, rapport);
            tirerPlanningSecurise(conn, rapport);
            tirerInscriptions(conn, rapport);
            tirerResultats(conn, rapport);
            tirerHistoriqueSecurise(conn, rapport);

            pousserUtilisateurs(conn, rapport, false);
            pousserPilotes(conn, rapport);
            pousserEpreuves(conn, rapport);
            pousserPlanningSecurise(conn, rapport);
            pousserInscriptions(conn, rapport);
            pousserResultats(conn, rapport, false);
            pousserHistoriqueSecurise(conn, rapport);

            conn.commit();
        } catch (Exception e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(autoCommitInitial);
        }
        return rapport;
    }

    /**
     * Réception des nouveautés de la base en ligne (fusion par date de modification)
     * SANS rien envoyer et SANS rien supprimer. Une ligne modifiée ici plus récemment qu'en ligne n'est pas écrasée. 
     * 
     * Un appareil resté en "retard" ne peut ainsi jamais RENVOYER en ligne des données que quelqu'un d'autre a supprimées entre-temps 
     * (ce qui les ferait réapparaître partout)...
     */
    public RapportSync recevoirNouveautes() throws Exception {
        RapportSync rapport = new RapportSync();
        Connection conn = DatabaseManager.getConnection();
        boolean autoCommitInitial = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            ecraser = false;
            tirerPilotes(conn, rapport);
            tirerEpreuves(conn, rapport);
            tirerPlanningSecurise(conn, rapport);
            tirerInscriptions(conn, rapport);
            tirerResultats(conn, rapport);
            completerIdsSupabase(conn);
            tirerHistoriqueSecurise(conn, rapport);
            conn.commit();
        } catch (Exception e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(autoCommitInitial);
        }
        return rapport;
    }

    /**
     * Bouton "Actualiser" du planning de la compétition
     */
    public RapportSync actualiserPlanning(boolean envoyer) throws Exception {
        RapportSync rapport = new RapportSync();
        // Lecture préalable donc sans réseau on échoue ici sans rien toucher en local
        Set<String>[] distant = lireUuidsPlanningDistant();

        Connection conn = DatabaseManager.getConnection();
        boolean autoCommitInitial = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            ecraser = false;
            tirerEpreuves(conn, rapport);
            completerIdsSupabase(conn);
            if (distant == null) {
                rapport.ajouterAvertissement(MESSAGE_PLANNING_ABSENT);
            } else if (envoyer) {
                pousserSuppressionsPlanning(conn, rapport);
                // Relu après l'envoi des suppressions : c'est l'état en ligne auquel on se compare
                Set<String>[] apres = lireUuidsPlanningDistant();
                if (apres == null) apres = distant;
                tirerPlanning(conn, rapport);
                supprimerPlanningSupprimeEnLigne(conn, rapport, apres[0], apres[1]);
                pousserPlanning(conn, rapport);
            } else {
                ecraser = true;
                tirerPlanning(conn, rapport);
                ecraser = false;
                supprimerPlanningLocalAbsentDuDistant(conn, rapport);
            }
            conn.commit();
        } catch (Exception e) {
            conn.rollback();
            throw e;
        } finally {
            ecraser = false;
            conn.setAutoCommit(autoCommitInitial);
        }
        return rapport;
    }

    /**
     * Base en ligne -> application (équivalent d'un "git pull").
     * Après l'opération, pilotes, épreuves, inscriptions et résultats de l'application sont
     * IDENTIQUES à ceux de la base en ligne : ce qui n'existe pas en ligne est supprimé en local.
     * PS : Les comptes utilisateurs ne sont pas touchés (et ils sont alignés au démarrage).
     */
    public RapportSync recevoirDepuisSupabase() throws Exception {
        RapportSync rapport = new RapportSync();
        // Lecture préalable
        JSONArray distPilotes = client.recuperer("pilotes", "numero_licence");
        JSONArray distEpreuves = client.recuperer("epreuves", "uuid");

        Connection conn = DatabaseManager.getConnection();
        boolean autoCommitInitial = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            // Base en ligne vide : la réception est AUTORISÉE
            // L'application devient alors vide
            boolean baseEnLigneVide = distPilotes.isEmpty() && distEpreuves.isEmpty();
            boolean ordinateurAvaitDesDonnees = compter(conn, "pilotes") > 0 || compter(conn, "epreuves") > 0
                    || compter(conn, "journees") > 0;

            ecraser = true;
            tirerPilotes(conn, rapport);
            tirerEpreuves(conn, rapport);
            boolean planningLu = tirerPlanningSecurise(conn, rapport);
            tirerInscriptions(conn, rapport);
            tirerResultats(conn, rapport);
            tirerHistoriqueSecurise(conn, rapport);

            supprimerLocalAbsentsDuDistant(conn, rapport, distPilotes, distEpreuves);
            if (planningLu) {
                supprimerPlanningLocalAbsentDuDistant(conn, rapport);
                viderSuppressionsPlanning(conn); // l'ordinateur est maintenant identique à la base en ligne
            }
            if (baseEnLigneVide && ordinateurAvaitDesDonnees) {
                rapport.ajouterAvertissement("La base en ligne était vide : les données de cet ordinateur ont été effacées "
                        + "pour être identiques (les comptes et l'historique des points sont conservés).");
            }

            conn.commit();
        } catch (Exception e) {
            conn.rollback();
            throw e;
        } finally {
            ecraser = false;
            conn.setAutoCommit(autoCommitInitial);
        }
        return rapport;
    }

    /**
     * Application -> base en ligne ("git push").
     * Après l'opération, la base en ligne est IDENTIQUE à l'application : ce qui n'existe pas en local
     * 
     * Pour : pilotes, épreuves, inscriptions, résultats , ils sont supprimés en ligne donc pour tous les appareils.
     * Les comptes de cet ordinateur sont envoyés mais aucun compte n'est supprimé en ligne : 
     * Donc concrètement un ordinateur ne contient que les comptes qui s'y sont connectés
     */
    public RapportSync envoyerVersSupabase() throws Exception {
        RapportSync rapport = new RapportSync();
        Connection conn = DatabaseManager.getConnection();
        boolean autoCommitInitial = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            if (compter(conn, "pilotes") == 0 && compter(conn, "epreuves") == 0
                    && (!client.recuperer("pilotes", "id").isEmpty() || !client.recuperer("epreuves", "id").isEmpty())) {
                throw new IllegalStateException(
                        "La base locale est vide : envoi annulé pour ne pas effacer la base en ligne.");
            }

            pousserUtilisateurs(conn, rapport, false);
            pousserPilotes(conn, rapport);
            pousserEpreuves(conn, rapport);
            boolean planningEnvoye = pousserPlanningSecurise(conn, rapport);
            pousserInscriptions(conn, rapport);
            pousserResultats(conn, rapport, false);
            pousserHistoriqueSecurise(conn, rapport);

            supprimerDistantAbsentsDuLocal(conn, rapport);
            if (planningEnvoye) {
                supprimerPlanningDistantAbsentDuLocal(conn, rapport);
                viderSuppressionsPlanning(conn); // la base en ligne est maintenant identique à l'ordinateur
            }

            conn.commit();
        } catch (Exception e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(autoCommitInitial);
        }
        return rapport;
    }

    private void supprimerLocalAbsentsDuDistant(Connection conn, RapportSync rapport,
                                                JSONArray distPilotes, JSONArray distEpreuves) throws Exception {
        Set<String> licences = new HashSet<>();
        for (int i = 0; i < distPilotes.length(); i++) {
            licences.add(cle(distPilotes.getJSONObject(i).optString("numero_licence", null)));
        }
        Set<String> uuids = new HashSet<>();
        for (int i = 0; i < distEpreuves.length(); i++) {
            uuids.add(cle(distEpreuves.getJSONObject(i).optString("uuid", null)));
        }

        // Épreuves et pilotes : leurs inscriptions/résultats/variables/barèmes partent avec (ON DELETE CASCADE).
        rapport.epreuvesSupprimees += supprimerLocalSiAbsent(conn,
                "SELECT id, uuid FROM epreuves", "DELETE FROM epreuves WHERE id = ?", uuids);
        rapport.pilotesSupprimes += supprimerLocalSiAbsent(conn,
                "SELECT id, numero_licence FROM pilotes", "DELETE FROM pilotes WHERE id = ?", licences);

        Set<String> inscriptions = clesDistantes("inscriptions_epreuve");
        Set<String> resultats = clesDistantes("resultats");
        rapport.inscriptionsSupprimees += supprimerLocalSiAbsent(conn,
                "SELECT i.id, p.numero_licence, e.uuid FROM inscriptions_epreuve i " +
                        "JOIN pilotes p ON p.id = i.pilote_id JOIN epreuves e ON e.id = i.epreuve_id",
                "DELETE FROM inscriptions_epreuve WHERE id = ?", inscriptions);
        rapport.resultatsSupprimes += supprimerLocalSiAbsent(conn,
                "SELECT r.id, p.numero_licence, e.uuid FROM resultats r " +
                        "JOIN pilotes p ON p.id = r.pilote_id JOIN epreuves e ON e.id = r.epreuve_id",
                "DELETE FROM resultats WHERE id = ?", resultats);
    }

    /** Parcourt le SELECT (1re colonne = id, les suivantes = clé métier) et supprime les lignes dont la clé est absente. */
    private int supprimerLocalSiAbsent(Connection conn, String select, String delete, Set<String> clesDistantes) throws SQLException {
        List<Integer> aSupprimer = new ArrayList<>();
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(select)) {
            int nbCols = rs.getMetaData().getColumnCount();
            while (rs.next()) {
                StringBuilder k = new StringBuilder();
                for (int c = 2; c <= nbCols; c++) {
                    if (c > 2) k.append('|');
                    k.append(cle(rs.getString(c)));
                }
                if (!clesDistantes.contains(k.toString())) aSupprimer.add(rs.getInt(1));
            }
        }
        int n = 0;
        try (PreparedStatement del = conn.prepareStatement(delete)) {
            for (int id : aSupprimer) {
                del.setInt(1, id);
                n += del.executeUpdate();
            }
        }
        return n;
    }

    /** Clés métier "licence|uuid_epreuve" des lignes distantes d'une table de liaison (inscriptions, résultats). */
    private Set<String> clesDistantes(String table) throws Exception {
        Set<String> cles = new HashSet<>();
        JSONArray lignes = client.recuperer(table, "pilote_id,epreuve_id,pilotes(numero_licence),epreuves(uuid)");
        for (int i = 0; i < lignes.length(); i++) {
            JSONObject r = lignes.getJSONObject(i);
            JSONObject p = r.optJSONObject("pilotes");
            JSONObject e = r.optJSONObject("epreuves");
            if (p == null || e == null) continue;
            cles.add(cle(p.optString("numero_licence", null)) + "|" + cle(e.optString("uuid", null)));
        }
        return cles;
    }

    private void supprimerDistantAbsentsDuLocal(Connection conn, RapportSync rapport) throws Exception {
        Set<String> licencesLocales = lireClesLocales(conn, "SELECT numero_licence FROM pilotes");
        Set<String> uuidsLocaux = lireClesLocales(conn, "SELECT uuid FROM epreuves");
        Set<String> inscriptionsLocales = lireClesLocales(conn,
                "SELECT p.numero_licence, e.uuid FROM inscriptions_epreuve i " +
                        "JOIN pilotes p ON p.id = i.pilote_id JOIN epreuves e ON e.id = i.epreuve_id");
        Set<String> resultatsLocaux = lireClesLocales(conn,
                "SELECT p.numero_licence, e.uuid FROM resultats r " +
                        "JOIN pilotes p ON p.id = r.pilote_id JOIN epreuves e ON e.id = r.epreuve_id");

        // Épreuves absentes en local : on efface explicitement leurs enfants côté serveur
        // (on ne suppose pas que Supabase a des ON DELETE CASCADE), puis l'épreuve elle-même.
        JSONArray epreuves = client.recuperer("epreuves", "id,uuid");
        for (int i = 0; i < epreuves.length(); i++) {
            JSONObject r = epreuves.getJSONObject(i);
            if (uuidsLocaux.contains(cle(r.optString("uuid", null)))) continue;
            int id = r.getInt("id");
            for (String enfant : new String[]{"resultats", "inscriptions_epreuve", "epreuve_parametres", "bareme_points", "atelier_epreuves"}) {
                client.supprimerOu(enfant, "epreuve_id=eq." + id);
            }
            client.supprimerOu("epreuves", "id=eq." + id);
            rapport.epreuvesSupprimees++;
        }

        JSONArray pilotes = client.recuperer("pilotes", "id,numero_licence");
        for (int i = 0; i < pilotes.length(); i++) {
            JSONObject r = pilotes.getJSONObject(i);
            if (licencesLocales.contains(cle(r.optString("numero_licence", null)))) continue;
            int id = r.getInt("id");
            client.supprimerOu("resultats", "pilote_id=eq." + id);
            client.supprimerOu("inscriptions_epreuve", "pilote_id=eq." + id);
            client.supprimerOu("pilotes", "id=eq." + id);
            rapport.pilotesSupprimes++;
        }

        rapport.inscriptionsSupprimees += supprimerDistantLiaisonsAbsentes("inscriptions_epreuve", inscriptionsLocales);
        rapport.resultatsSupprimes += supprimerDistantLiaisonsAbsentes("resultats", resultatsLocaux);
    }

    private int supprimerDistantLiaisonsAbsentes(String table, Set<String> clesLocales) throws Exception {
        int n = 0;
        JSONArray lignes = client.recuperer(table, "pilote_id,epreuve_id,pilotes(numero_licence),epreuves(uuid)");
        for (int i = 0; i < lignes.length(); i++) {
            JSONObject r = lignes.getJSONObject(i);
            JSONObject p = r.optJSONObject("pilotes");
            JSONObject e = r.optJSONObject("epreuves");
            if (p == null || e == null) continue;
            String k = cle(p.optString("numero_licence", null)) + "|" + cle(e.optString("uuid", null));
            if (clesLocales.contains(k)) continue;
            client.supprimerOu(table, "pilote_id=eq." + r.getInt("pilote_id") + "&epreuve_id=eq." + r.getInt("epreuve_id"));
            n++;
        }
        return n;
    }

    private Set<String> lireClesLocales(Connection conn, String sql) throws SQLException {
        Set<String> cles = new HashSet<>();
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            int nbCols = rs.getMetaData().getColumnCount();
            while (rs.next()) {
                StringBuilder k = new StringBuilder();
                for (int c = 1; c <= nbCols; c++) {
                    if (c > 1) k.append('|');
                    k.append(cle(rs.getString(c)));
                }
                cles.add(k.toString());
            }
        }
        return cles;
    }

    private int compter(Connection conn, String table) throws SQLException {
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + table)) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    /** Normalise une clé métier (licence ou uuid) pour la comparer sans souci de majuscules/espaces. */
    private String cle(String valeur) {
        return valeur == null ? "" : valeur.trim().toLowerCase();
    }

    //  COMPTES UTILISATEURS : envoi seulement

    /** seulementAEnvoyer : vrai pour n'envoyer que les comptes créés ou modifiés */
    private void pousserUtilisateurs(Connection conn, RapportSync rapport, boolean seulementAEnvoyer) throws Exception {
        List<Integer> envoyes = new ArrayList<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT id, identifiant, mot_de_passe, role, actif, updated_at, a_creer FROM utilisateurs"
                             + (seulementAEnvoyer ? " WHERE a_envoyer = TRUE" : ""))) {
            while (rs.next()) {
                boolean nouveau = rs.getBoolean("a_creer");
                JSONObject payload = new JSONObject();
                payload.put("identifiant", rs.getString("identifiant"));
                payload.put("mot_de_passe", rs.getString("mot_de_passe"));
                payload.put("role", rs.getString("role"));
                payload.put("actif", rs.getBoolean("actif"));
                payload.put("updated_at", versIso(rs.getTimestamp("updated_at")));

                if (nouveau) {
                    // Compte créé ici : AJOUTÉ seulement si l'identifiant n'existe pas en ligne
                    // Sinon il n'est pas envoyé et reste en attente
                    String identifiant = rs.getString("identifiant");
                    if (ComptesSupabase.existe(client, identifiant)) {
                        rapport.comptesEnConflit.add(identifiant);
                        continue;
                    }
                    client.inserer("utilisateurs", new JSONArray().put(payload));
                } else {
                    // Compte déjà en ligne, modifié ici : fusion par identifiant
                    client.envoyer("utilisateurs", payload, "identifiant");
                }
                rapport.utilisateursEnvoyes++;
                envoyes.add(rs.getInt("id"));
            }
        }
        // Comptes maintenant en ligne (validé avec le reste de la transaction)
        try (PreparedStatement ps = conn.prepareStatement("UPDATE utilisateurs SET a_envoyer = FALSE, a_creer = FALSE WHERE id = ?")) {
            for (int id : envoyes) {
                ps.setInt(1, id);
                ps.executeUpdate();
            }
        }
        if (!rapport.comptesEnConflit.isEmpty()) {
            rapport.ajouterAvertissement(messageConflitComptes(rapport.comptesEnConflit));
        }
    }

    /** Message affiché quand des comptes créés en local n'ont pas été envoyés (identifiant déjà pris en ligne) */
    public static String messageConflitComptes(List<String> identifiants) {
        if (identifiants.size() == 1) {
            return "Le compte « " + identifiants.get(0) + " » existe déjà en ligne : il n'a pas été envoyé. "
                    + "Supprimez-le ici ou recréez-le avec un autre identifiant.";
        }
        return "Les comptes « " + String.join(" », « ", identifiants) + " » existent déjà en ligne : ils n'ont pas "
                + "été envoyés. Supprimez-les ici ou recréez-les avec d'autres identifiants.";
    }

    //  PILOTES

    private void tirerPilotes(Connection conn, RapportSync rapport) throws Exception {
        JSONArray distantes = client.recuperer("pilotes", "*");
        for (int i = 0; i < distantes.length(); i++) {
            JSONObject r = distantes.getJSONObject(i);
            String licence = r.getString("numero_licence");
            Instant majDistante = lireInstant(r, "updated_at");

            Integer localId = trouverId(conn, "SELECT id FROM pilotes WHERE numero_licence = ?", licence);
            if (localId != null) {
                Instant majLocale = lireInstantLocal(conn, "pilotes", localId);
                if (estPlusRecent(majDistante, majLocale)) {
                    try (PreparedStatement maj = conn.prepareStatement(
                            "UPDATE pilotes SET uuid=?, nom=?, prenom=?, departement=?, poids=?, email=?, " +
                                    "annee_naissance=?, genre=?, updated_at=? WHERE id=?")) {
                        maj.setString(1, r.getString("uuid"));
                        maj.setString(2, r.getString("nom"));
                        maj.setString(3, r.getString("prenom"));
                        maj.setString(4, r.optString("departement", null));
                        setNullableDouble(maj, 5, r, "poids");
                        maj.setString(6, r.optString("email", null));
                        setNullableInt(maj, 7, r, "annee_naissance");
                        maj.setString(8, r.optString("genre", null));
                        maj.setTimestamp(9, Timestamp.from(majDistante != null ? majDistante : Instant.now()));
                        maj.setInt(10, localId);
                        maj.executeUpdate();
                    }
                    recevoirCategorie(conn, localId, r);
                    rapport.pilotesRecus++;
                } else {
                    try (PreparedStatement maj = conn.prepareStatement("UPDATE pilotes SET uuid=? WHERE id=? AND uuid IS NULL")) {
                        maj.setString(1, r.getString("uuid"));
                        maj.setInt(2, localId);
                        maj.executeUpdate();
                    }
                }
            } else {
                try (PreparedStatement ins = conn.prepareStatement(
                        "INSERT INTO pilotes (uuid, numero_licence, nom, prenom, departement, poids, email, annee_naissance, genre, updated_at) " +
                                "VALUES (?,?,?,?,?,?,?,?,?,?)")) {
                    ins.setString(1, r.getString("uuid"));
                    ins.setString(2, licence);
                    ins.setString(3, r.getString("nom"));
                    ins.setString(4, r.getString("prenom"));
                    ins.setString(5, r.optString("departement", null));
                    setNullableDouble(ins, 6, r, "poids");
                    ins.setString(7, r.optString("email", null));
                    setNullableInt(ins, 8, r, "annee_naissance");
                    ins.setString(9, r.optString("genre", null));
                    ins.setTimestamp(10, Timestamp.from(majDistante != null ? majDistante : Instant.now()));
                    ins.executeUpdate();
                }
                recevoirCategorie(conn, trouverId(conn, "SELECT id FROM pilotes WHERE numero_licence = ?", licence), r);
                rapport.pilotesRecus++;
            }
        }
    }

    /**
     * Numéro de pilote et catégorie reçus de Supabase 
	 */
    private void recevoirCategorie(Connection conn, Integer localId, JSONObject r) throws SQLException {
        if (localId == null || !r.has("categorie")) return;
        try (PreparedStatement maj = conn.prepareStatement("UPDATE pilotes SET categorie=? WHERE id=?")) {
            maj.setString(1, Categorie.depuisCode(r.optString("categorie", null)).name());
            maj.setInt(2, localId);
            maj.executeUpdate();
        }
        if (!r.has("numero_pilote")) return;
        Integer numero = r.isNull("numero_pilote") ? null : r.getInt("numero_pilote");
        if (numero != null) {
            Integer autre = trouverId(conn, "SELECT id FROM pilotes WHERE numero_pilote = ? AND id <> ?", numero, localId);
            if (autre != null) return;
        }
        try (PreparedStatement maj = conn.prepareStatement("UPDATE pilotes SET numero_pilote=? WHERE id=?")) {
            if (numero != null) maj.setInt(1, numero); else maj.setNull(1, Types.INTEGER);
            maj.setInt(2, localId);
            maj.executeUpdate();
        }
    }

    private void pousserPilotes(Connection conn, RapportSync rapport) throws Exception {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT id, uuid, numero_licence, nom, prenom, departement, poids, email, annee_naissance, genre, " +
                     "numero_pilote, categorie, updated_at FROM pilotes")) {
            while (rs.next()) {
                JSONObject payload = new JSONObject();
                payload.put("uuid", rs.getString("uuid"));
                payload.put("numero_licence", rs.getString("numero_licence"));
                payload.put("nom", rs.getString("nom"));
                payload.put("prenom", rs.getString("prenom"));
                mettreOuNull(payload, "departement", rs.getString("departement"));
                mettreDoubleOuNull(payload, "poids", rs, "poids");
                mettreOuNull(payload, "email", rs.getString("email"));
                mettreIntOuNull(payload, "annee_naissance", rs, "annee_naissance");
                mettreOuNull(payload, "genre", rs.getString("genre"));
                mettreIntOuNull(payload, "numero_pilote", rs, "numero_pilote");
                payload.put("categorie", Categorie.depuisCode(rs.getString("categorie")).name());
                payload.put("updated_at", versIso(rs.getTimestamp("updated_at")));

                // Fusion par numéro de licence : évite de créer un doublon si deux appareils
                // ont inscrit le même pilote indépendamment avant leur première synchronisation.
                JSONObject retour = client.envoyer("pilotes", payload, "numero_licence");
                try (PreparedStatement maj = conn.prepareStatement("UPDATE pilotes SET uuid=?, supabase_id=? WHERE id=?")) {
                    maj.setString(1, retour.getString("uuid"));
                    maj.setInt(2, retour.getInt("id"));
                    maj.setInt(3, rs.getInt("id"));
                    maj.executeUpdate();
                }
                rapport.pilotesEnvoyes++;
            }
        }
    }

    //  ÉPREUVES (+ variables + barème)

    private void tirerEpreuves(Connection conn, RapportSync rapport) throws Exception {
        JSONArray distantes = client.recuperer("epreuves", "*,epreuve_parametres(*),bareme_points(*)");
        for (int i = 0; i < distantes.length(); i++) {
            JSONObject r = distantes.getJSONObject(i);
            String uuid = r.getString("uuid");
            Instant majDistante = lireInstant(r, "updated_at");

            Integer localId = trouverId(conn, "SELECT id FROM epreuves WHERE uuid = ?", uuid);
            boolean doitRemplacerEnfants = false;

            if (localId != null) {
                Instant majLocale = lireInstantLocal(conn, "epreuves", localId);
                if (estPlusRecent(majDistante, majLocale)) {
                    try (PreparedStatement maj = conn.prepareStatement(
                            "UPDATE epreuves SET nom=?, description=?, mode_calcul=?, formule=?, valeur_cle=?, sens_classement=?, " +
                                    "afficher_classement=?, compte_dans_general=?, actif=?, ordre=?, updated_at=? WHERE id=?")) {
                        maj.setString(1, r.getString("nom"));
                        maj.setString(2, r.optString("description", null));
                        maj.setString(3, r.getString("mode_calcul"));
                        maj.setString(4, r.optString("formule", null));
                        maj.setString(5, r.optString("valeur_cle", null));
                        maj.setString(6, r.getString("sens_classement"));
                        maj.setBoolean(7, r.getBoolean("afficher_classement"));
                        maj.setBoolean(8, r.getBoolean("compte_dans_general"));
                        maj.setBoolean(9, r.getBoolean("actif"));
                        maj.setInt(10, r.optInt("ordre", 0));
                        maj.setTimestamp(11, Timestamp.from(majDistante != null ? majDistante : Instant.now()));
                        maj.setInt(12, localId);
                        maj.executeUpdate();
                    }
                    doitRemplacerEnfants = true;
                    rapport.epreuvesRecues++;
                }
            } else {
                try (PreparedStatement ins = conn.prepareStatement(
                        "INSERT INTO epreuves (uuid, nom, description, mode_calcul, formule, valeur_cle, sens_classement, " +
                                "afficher_classement, compte_dans_general, actif, ordre, updated_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    ins.setString(1, uuid);
                    ins.setString(2, r.getString("nom"));
                    ins.setString(3, r.optString("description", null));
                    ins.setString(4, r.getString("mode_calcul"));
                    ins.setString(5, r.optString("formule", null));
                    ins.setString(6, r.optString("valeur_cle", null));
                    ins.setString(7, r.getString("sens_classement"));
                    ins.setBoolean(8, r.getBoolean("afficher_classement"));
                    ins.setBoolean(9, r.getBoolean("compte_dans_general"));
                    ins.setBoolean(10, r.getBoolean("actif"));
                    ins.setInt(11, r.optInt("ordre", 0));
                    ins.setTimestamp(12, Timestamp.from(majDistante != null ? majDistante : Instant.now()));
                    ins.executeUpdate();
                    try (ResultSet keys = ins.getGeneratedKeys()) {
                        if (keys.next()) localId = keys.getInt(1);
                    }
                }
                doitRemplacerEnfants = true;
                rapport.epreuvesRecues++;
            }

            if (doitRemplacerEnfants && localId != null) {
                try (PreparedStatement del1 = conn.prepareStatement("DELETE FROM epreuve_parametres WHERE epreuve_id = ?")) {
                    del1.setInt(1, localId);
                    del1.executeUpdate();
                }
                try (PreparedStatement del2 = conn.prepareStatement("DELETE FROM bareme_points WHERE epreuve_id = ?")) {
                    del2.setInt(1, localId);
                    del2.executeUpdate();
                }
                JSONArray parametres = r.optJSONArray("epreuve_parametres");
                if (parametres != null && parametres.length() > 0) {
                    try (PreparedStatement ins = conn.prepareStatement(
                            "INSERT INTO epreuve_parametres (epreuve_id, nom_variable, label, unite, obligatoire, ordre) VALUES (?,?,?,?,?,?)")) {
                        for (int j = 0; j < parametres.length(); j++) {
                            JSONObject p = parametres.getJSONObject(j);
                            ins.setInt(1, localId);
                            ins.setString(2, p.getString("nom_variable"));
                            ins.setString(3, p.getString("label"));
                            ins.setString(4, p.optString("unite", null));
                            ins.setBoolean(5, p.optBoolean("obligatoire", true));
                            ins.setInt(6, p.optInt("ordre", 0));
                            ins.addBatch();
                        }
                        ins.executeBatch();
                    }
                }
                JSONArray bareme = r.optJSONArray("bareme_points");
                if (bareme != null && bareme.length() > 0) {
                    try (PreparedStatement ins = conn.prepareStatement(
                            "INSERT INTO bareme_points (epreuve_id, rang, points) VALUES (?,?,?)")) {
                        for (int j = 0; j < bareme.length(); j++) {
                            JSONObject b = bareme.getJSONObject(j);
                            ins.setInt(1, localId);
                            ins.setInt(2, b.getInt("rang"));
                            ins.setDouble(3, b.getDouble("points"));
                            ins.addBatch();
                        }
                        ins.executeBatch();
                    }
                }
            }
        }
    }

    private void pousserEpreuves(Connection conn, RapportSync rapport) throws Exception {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT id, uuid, nom, description, mode_calcul, formule, valeur_cle, sens_classement, " +
                             "afficher_classement, compte_dans_general, actif, ordre, updated_at FROM epreuves")) {
            while (rs.next()) {
                int localId = rs.getInt("id");
                JSONObject payload = new JSONObject();
                payload.put("uuid", rs.getString("uuid"));
                payload.put("nom", rs.getString("nom"));
                mettreOuNull(payload, "description", rs.getString("description"));
                payload.put("mode_calcul", rs.getString("mode_calcul"));
                mettreOuNull(payload, "formule", rs.getString("formule"));
                mettreOuNull(payload, "valeur_cle", rs.getString("valeur_cle"));
                payload.put("sens_classement", rs.getString("sens_classement"));
                payload.put("afficher_classement", rs.getBoolean("afficher_classement"));
                payload.put("compte_dans_general", rs.getBoolean("compte_dans_general"));
                payload.put("actif", rs.getBoolean("actif"));
                payload.put("ordre", rs.getInt("ordre"));
                payload.put("updated_at", versIso(rs.getTimestamp("updated_at")));

                JSONObject retour = client.envoyer("epreuves", payload, "uuid");
                int supabaseId = retour.getInt("id");
                try (PreparedStatement maj = conn.prepareStatement("UPDATE epreuves SET supabase_id=? WHERE id=?")) {
                    maj.setInt(1, supabaseId);
                    maj.setInt(2, localId);
                    maj.executeUpdate();
                }
                rapport.epreuvesEnvoyees++;

                // Variables et barème : on remplace tout côté serveur (même principe que la
                // modification d'une épreuve dans l'application : effacer puis réécrire).
                List<JSONObject> parametresPayload = new ArrayList<>();
                try (PreparedStatement sel = conn.prepareStatement(
                        "SELECT nom_variable, label, unite, obligatoire, ordre FROM epreuve_parametres WHERE epreuve_id = ?")) {
                    sel.setInt(1, localId);
                    try (ResultSet rp = sel.executeQuery()) {
                        while (rp.next()) {
                            JSONObject p = new JSONObject();
                            p.put("epreuve_id", supabaseId);
                            p.put("nom_variable", rp.getString("nom_variable"));
                            p.put("label", rp.getString("label"));
                            mettreOuNull(p, "unite", rp.getString("unite"));
                            p.put("obligatoire", rp.getBoolean("obligatoire"));
                            p.put("ordre", rp.getInt("ordre"));
                            parametresPayload.add(p);
                        }
                    }
                }
                client.supprimerOu("epreuve_parametres", "epreuve_id=eq." + supabaseId);
                client.inserer("epreuve_parametres", new JSONArray(parametresPayload));

                List<JSONObject> baremePayload = new ArrayList<>();
                try (PreparedStatement sel = conn.prepareStatement(
                        "SELECT rang, points FROM bareme_points WHERE epreuve_id = ?")) {
                    sel.setInt(1, localId);
                    try (ResultSet rb = sel.executeQuery()) {
                        while (rb.next()) {
                            JSONObject b = new JSONObject();
                            b.put("epreuve_id", supabaseId);
                            b.put("rang", rb.getInt("rang"));
                            b.put("points", rb.getDouble("points"));
                            baremePayload.add(b);
                        }
                    }
                }
                client.supprimerOu("bareme_points", "epreuve_id=eq." + supabaseId);
                client.inserer("bareme_points", new JSONArray(baremePayload));
            }
        }
    }

    //  PLANNING (journées > ateliers > épreuves)

    private static final String MESSAGE_PLANNING_ABSENT = "Le planning (journées et ateliers) n'a pas été synchronisé : les tables correspondantes n'existent pas encore en ligne. ";

    /**
     * Réception du planning sans jamais bloquer le reste de la synchronisation : si les tables n'existent pas
     * encore côté Supabase (script v5 pas encore exécuté), on ajoute un avertissement et on continue.
     * @return vrai si le planning distant a pu être lu.
     */
    private boolean tirerPlanningSecurise(Connection conn, RapportSync rapport) {
        try {
            tirerPlanning(conn, rapport);
            return true;
        } catch (Exception e) {
            rapport.ajouterAvertissement(MESSAGE_PLANNING_ABSENT);
            return false;
        }
    }

    /** @return vrai si le planning local a pu être envoyé. */
    private boolean pousserPlanningSecurise(Connection conn, RapportSync rapport) {
        try {
            pousserPlanning(conn, rapport);
            return true;
        } catch (Exception e) {
            rapport.ajouterAvertissement(MESSAGE_PLANNING_ABSENT);
            return false;
        }
    }

    private void tirerPlanning(Connection conn, RapportSync rapport) throws Exception {
        JSONArray journees = client.recuperer("journees", "*");
        JSONArray ateliers = client.recuperer("ateliers", "*,journees(uuid),atelier_epreuves(ordre,epreuves(uuid))");
        // Journées/ateliers supprimés ici et pas encore supprimés en ligne : on ne les recopie pas
        Set<String> supprimesIci = ecraser ? new HashSet<>()
                : lireClesLocales(conn, "SELECT uuid FROM planning_suppressions");

        for (int i = 0; i < journees.length(); i++) {
            JSONObject r = journees.getJSONObject(i);
            String uuid = r.getString("uuid");
            if (supprimesIci.contains(cle(uuid))) continue;
            Instant majDistante = lireInstant(r, "updated_at");
            java.sql.Date date = r.isNull("date_journee") || r.optString("date_journee", "").isBlank()
                    ? null : java.sql.Date.valueOf(r.getString("date_journee"));

            Integer localId = trouverId(conn, "SELECT id FROM journees WHERE uuid = ?", uuid);
            if (localId != null) {
                if (estPlusRecent(majDistante, lireInstantLocal(conn, "journees", localId))) {
                    try (PreparedStatement maj = conn.prepareStatement(
                            "UPDATE journees SET nom=?, date_journee=?, ordre=?, updated_at=?, en_ligne=TRUE WHERE id=?")) {
                        maj.setString(1, r.getString("nom"));
                        maj.setDate(2, date);
                        maj.setInt(3, r.optInt("ordre", 0));
                        maj.setTimestamp(4, Timestamp.from(majDistante != null ? majDistante : Instant.now()));
                        maj.setInt(5, localId);
                        maj.executeUpdate();
                    }
                    rapport.planningRecu++;
                } else {
                    marquerEnLigne(conn, "journees", localId);
                }
            } else {
                try (PreparedStatement ins = conn.prepareStatement(
                        "INSERT INTO journees (uuid, nom, date_journee, ordre, updated_at, en_ligne) VALUES (?,?,?,?,?,TRUE)")) {
                    ins.setString(1, uuid);
                    ins.setString(2, r.getString("nom"));
                    ins.setDate(3, date);
                    ins.setInt(4, r.optInt("ordre", 0));
                    ins.setTimestamp(5, Timestamp.from(majDistante != null ? majDistante : Instant.now()));
                    ins.executeUpdate();
                }
                rapport.planningRecu++;
            }
        }

        for (int i = 0; i < ateliers.length(); i++) {
            JSONObject r = ateliers.getJSONObject(i);
            JSONObject journeeEmb = r.optJSONObject("journees");
            if (journeeEmb == null) continue;
            Integer journeeId = trouverId(conn, "SELECT id FROM journees WHERE uuid = ?", journeeEmb.optString("uuid", null));
            if (journeeId == null) continue;

            String uuid = r.getString("uuid");
            if (supprimesIci.contains(cle(uuid))) continue;
            Instant majDistante = lireInstant(r, "updated_at");
            Integer localId = trouverId(conn, "SELECT id FROM ateliers WHERE uuid = ?", uuid);
            boolean remplacerEpreuves = false;

            if (localId != null) {
                if (estPlusRecent(majDistante, lireInstantLocal(conn, "ateliers", localId))) {
                    try (PreparedStatement maj = conn.prepareStatement(
                            "UPDATE ateliers SET journee_id=?, nom=?, creneau=?, heure_debut=?, heure_fin=?, lieu=?, responsable=?, " +
                                    "ordre=?, updated_at=?, en_ligne=TRUE WHERE id=?")) {
                        maj.setInt(1, journeeId);
                        maj.setString(2, r.getString("nom"));
                        maj.setString(3, r.getString("creneau"));
                        maj.setString(4, r.optString("heure_debut", null));
                        maj.setString(5, r.optString("heure_fin", null));
                        maj.setString(6, r.optString("lieu", null));
                        maj.setString(7, r.optString("responsable", null));
                        maj.setInt(8, r.optInt("ordre", 0));
                        maj.setTimestamp(9, Timestamp.from(majDistante != null ? majDistante : Instant.now()));
                        maj.setInt(10, localId);
                        maj.executeUpdate();
                    }
                    remplacerEpreuves = true;
                    rapport.planningRecu++;
                } else {
                    marquerEnLigne(conn, "ateliers", localId);
                }
            } else {
                try (PreparedStatement ins = conn.prepareStatement(
                        "INSERT INTO ateliers (uuid, journee_id, nom, creneau, heure_debut, heure_fin, lieu, responsable, ordre, updated_at, en_ligne) " +
                                "VALUES (?,?,?,?,?,?,?,?,?,?,TRUE)", Statement.RETURN_GENERATED_KEYS)) {
                    ins.setString(1, uuid);
                    ins.setInt(2, journeeId);
                    ins.setString(3, r.getString("nom"));
                    ins.setString(4, r.getString("creneau"));
                    ins.setString(5, r.optString("heure_debut", null));
                    ins.setString(6, r.optString("heure_fin", null));
                    ins.setString(7, r.optString("lieu", null));
                    ins.setString(8, r.optString("responsable", null));
                    ins.setInt(9, r.optInt("ordre", 0));
                    ins.setTimestamp(10, Timestamp.from(majDistante != null ? majDistante : Instant.now()));
                    ins.executeUpdate();
                    try (ResultSet keys = ins.getGeneratedKeys()) {
                        if (keys.next()) localId = keys.getInt(1);
                    }
                }
                remplacerEpreuves = true;
                rapport.planningRecu++;
            }

            if (remplacerEpreuves && localId != null) {
                try (PreparedStatement del = conn.prepareStatement("DELETE FROM atelier_epreuves WHERE atelier_id = ?")) {
                    del.setInt(1, localId);
                    del.executeUpdate();
                }
                JSONArray liens = r.optJSONArray("atelier_epreuves");
                if (liens == null) continue;
                for (int k = 0; k < liens.length(); k++) {
                    JSONObject lien = liens.getJSONObject(k);
                    JSONObject epreuveEmb = lien.optJSONObject("epreuves");
                    if (epreuveEmb == null) continue;
                    Integer epreuveId = trouverId(conn, "SELECT id FROM epreuves WHERE uuid = ?", epreuveEmb.optString("uuid", null));
                    if (epreuveId == null) continue;
                    // Une épreuve = un seul atelier : on la retire d'un éventuel autre atelier local avant de la placer ici
                    try (PreparedStatement retirer = conn.prepareStatement("DELETE FROM atelier_epreuves WHERE epreuve_id = ?");
                         PreparedStatement ajouter = conn.prepareStatement(
                                 "INSERT INTO atelier_epreuves (atelier_id, epreuve_id, ordre) VALUES (?,?,?)")) {
                        retirer.setInt(1, epreuveId);
                        retirer.executeUpdate();
                        ajouter.setInt(1, localId);
                        ajouter.setInt(2, epreuveId);
                        ajouter.setInt(3, lien.optInt("ordre", 0));
                        ajouter.executeUpdate();
                    }
                }
            }
        }
    }

    private void pousserPlanning(Connection conn, RapportSync rapport) throws Exception {
        // 1) Journées
        java.util.Map<String, Integer> idJourneeDistant = new java.util.HashMap<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT id, uuid, nom, date_journee, ordre, updated_at FROM journees")) {
            while (rs.next()) {
                JSONObject payload = new JSONObject();
                payload.put("uuid", rs.getString("uuid"));
                payload.put("nom", rs.getString("nom"));
                java.sql.Date d = rs.getDate("date_journee");
                payload.put("date_journee", d == null ? JSONObject.NULL : d.toString());
                payload.put("ordre", rs.getInt("ordre"));
                payload.put("updated_at", versIso(rs.getTimestamp("updated_at")));
                JSONObject retour = client.envoyer("journees", payload, "uuid");
                idJourneeDistant.put(cle(rs.getString("uuid")), retour.getInt("id"));
                marquerEnLigne(conn, "journees", rs.getInt("id"));
                rapport.planningEnvoye++;
            }
        }

        // 2) Ateliers (les liens avec les épreuves sont posés ensuite, une fois tous les ateliers envoyés)
        java.util.Map<Integer, List<int[]>> liensParAtelierDistant = new java.util.LinkedHashMap<>();
        int epreuvesPasEnLigne = 0;
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT a.id, a.uuid, a.nom, a.creneau, a.heure_debut, a.heure_fin, a.lieu, a.responsable, a.ordre, a.updated_at, " +
                             "j.uuid AS journee_uuid FROM ateliers a JOIN journees j ON j.id = a.journee_id")) {
            while (rs.next()) {
                Integer journeeDistantId = idJourneeDistant.get(cle(rs.getString("journee_uuid")));
                if (journeeDistantId == null) continue;
                JSONObject payload = new JSONObject();
                payload.put("uuid", rs.getString("uuid"));
                payload.put("journee_id", journeeDistantId);
                payload.put("nom", rs.getString("nom"));
                payload.put("creneau", rs.getString("creneau"));
                mettreOuNull(payload, "heure_debut", rs.getString("heure_debut"));
                mettreOuNull(payload, "heure_fin", rs.getString("heure_fin"));
                mettreOuNull(payload, "lieu", rs.getString("lieu"));
                mettreOuNull(payload, "responsable", rs.getString("responsable"));
                payload.put("ordre", rs.getInt("ordre"));
                payload.put("updated_at", versIso(rs.getTimestamp("updated_at")));
                JSONObject retour = client.envoyer("ateliers", payload, "uuid");
                int atelierDistantId = retour.getInt("id");
                marquerEnLigne(conn, "ateliers", rs.getInt("id"));
                rapport.planningEnvoye++;

                List<int[]> liens = new ArrayList<>();
                try (PreparedStatement sel = conn.prepareStatement(
                        "SELECT e.supabase_id, ae.ordre FROM atelier_epreuves ae JOIN epreuves e ON e.id = ae.epreuve_id " +
                                "WHERE ae.atelier_id = ? AND e.supabase_id IS NOT NULL")) {
                    sel.setInt(1, rs.getInt("id"));
                    try (ResultSet rl = sel.executeQuery()) {
                        while (rl.next()) liens.add(new int[]{rl.getInt(1), rl.getInt(2)});
                    }
                }
                liensParAtelierDistant.put(atelierDistantId, liens);
                try (PreparedStatement nb = conn.prepareStatement(
                        "SELECT COUNT(*) FROM atelier_epreuves ae JOIN epreuves e ON e.id = ae.epreuve_id " +
                                "WHERE ae.atelier_id = ? AND e.supabase_id IS NULL")) {
                    nb.setInt(1, rs.getInt("id"));
                    try (ResultSet rn = nb.executeQuery()) {
                        if (rn.next()) epreuvesPasEnLigne += rn.getInt(1);
                    }
                }
            }
        }
        if (epreuvesPasEnLigne > 0) {
            rapport.ajouterAvertissement((epreuvesPasEnLigne == 1
                    ? "1 épreuve placée dans un atelier n'est pas encore en ligne : elle n'a pas été envoyée avec l'atelier."
                    : epreuvesPasEnLigne + " épreuves placées dans des ateliers ne sont pas encore en ligne : elles n'ont pas été envoyées avec leurs ateliers.")
                    + " Faites une synchronisation complète (écran « Synchronisation en ligne »).");
        }

        // 3) Épreuves des ateliers : on efface d'abord TOUS les anciens liens concernés (côté atelier ET côté épreuve,
        //    pour respecter « une épreuve = un seul atelier » quand une épreuve a changé d'atelier), puis on réécrit.
        for (var entree : liensParAtelierDistant.entrySet()) {
            client.supprimerOu("atelier_epreuves", "atelier_id=eq." + entree.getKey());
            for (int[] lien : entree.getValue()) {
                client.supprimerOu("atelier_epreuves", "epreuve_id=eq." + lien[0]);
            }
        }
        for (var entree : liensParAtelierDistant.entrySet()) {
            List<JSONObject> lignes = new ArrayList<>();
            for (int[] lien : entree.getValue()) {
                JSONObject l = new JSONObject();
                l.put("atelier_id", entree.getKey());
                l.put("epreuve_id", lien[0]);
                l.put("ordre", lien[1]);
                lignes.add(l);
            }
            client.inserer("atelier_epreuves", new JSONArray(lignes));
        }
    }

    /** Miroir « base en ligne -> application » : supprime en local journées et ateliers absents en ligne. */
    private void supprimerPlanningLocalAbsentDuDistant(Connection conn, RapportSync rapport) throws Exception {
        JSONArray journees = client.recuperer("journees", "uuid");
        JSONArray ateliers = client.recuperer("ateliers", "uuid");
        // Mode miroir : un planning en ligne vide vide aussi le planning local (base en ligne vide comprise).

        Set<String> uuidsJournees = new HashSet<>();
        for (int i = 0; i < journees.length(); i++) uuidsJournees.add(cle(journees.getJSONObject(i).optString("uuid", null)));
        Set<String> uuidsAteliers = new HashSet<>();
        for (int i = 0; i < ateliers.length(); i++) uuidsAteliers.add(cle(ateliers.getJSONObject(i).optString("uuid", null)));

        rapport.planningSupprime += supprimerLocalSiAbsent(conn,
                "SELECT id, uuid FROM ateliers", "DELETE FROM ateliers WHERE id = ?", uuidsAteliers);
        rapport.planningSupprime += supprimerLocalSiAbsent(conn,
                "SELECT id, uuid FROM journees", "DELETE FROM journees WHERE id = ?", uuidsJournees);
    }

    /** Miroir « application -> base en ligne » : supprime en ligne journées et ateliers absents en local. */
    private void supprimerPlanningDistantAbsentDuLocal(Connection conn, RapportSync rapport) throws Exception {
        Set<String> uuidsAteliersLocaux = lireClesLocales(conn, "SELECT uuid FROM ateliers");
        Set<String> uuidsJourneesLocales = lireClesLocales(conn, "SELECT uuid FROM journees");

        JSONArray ateliers = client.recuperer("ateliers", "id,uuid");
        for (int i = 0; i < ateliers.length(); i++) {
            JSONObject r = ateliers.getJSONObject(i);
            if (uuidsAteliersLocaux.contains(cle(r.optString("uuid", null)))) continue;
            int id = r.getInt("id");
            client.supprimerOu("atelier_epreuves", "atelier_id=eq." + id);
            client.supprimerOu("ateliers", "id=eq." + id);
            rapport.planningSupprime++;
        }
        JSONArray journees = client.recuperer("journees", "id,uuid");
        for (int i = 0; i < journees.length(); i++) {
            JSONObject r = journees.getJSONObject(i);
            if (uuidsJourneesLocales.contains(cle(r.optString("uuid", null)))) continue;
            int id = r.getInt("id");
            // Ateliers restants de cette journée (rattachés à une journée supprimée) : on les retire d'abord
            JSONArray enfants = client.recuperer("ateliers", "id,journee_id");
            for (int k = 0; k < enfants.length(); k++) {
                JSONObject enfant = enfants.getJSONObject(k);
                if (enfant.optInt("journee_id", -1) != id) continue;
                int atelierId = enfant.getInt("id");
                client.supprimerOu("atelier_epreuves", "atelier_id=eq." + atelierId);
                client.supprimerOu("ateliers", "id=eq." + atelierId);
            }
            client.supprimerOu("journees", "id=eq." + id);
            rapport.planningSupprime++;
        }
    }

    private void marquerEnLigne(Connection conn, String table, int id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("UPDATE " + table + " SET en_ligne = TRUE WHERE id = ?")) {
            ps.setInt(1, id);
            ps.executeUpdate();
        }
    }

    private void viderSuppressionsPlanning(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM planning_suppressions");
        }
    }

    /**
     * uuid des journées [0] et des ateliers [1] présents en ligne, ou null si les tables du planning
     * n'existent pas encore en ligne. Une coupure réseau fait échouer l'appel
     */
    @SuppressWarnings("unchecked")
    private Set<String>[] lireUuidsPlanningDistant() throws Exception {
        JSONArray journees;
        JSONArray ateliers;
        try {
            journees = client.recuperer("journees", "uuid");
            ateliers = client.recuperer("ateliers", "uuid");
        } catch (Exception e) {
            if (tablePlanningAbsente(e)) return null;
            throw e;
        }
        Set<String> uuidsJournees = new HashSet<>();
        for (int i = 0; i < journees.length(); i++) uuidsJournees.add(cle(journees.getJSONObject(i).optString("uuid", null)));
        Set<String> uuidsAteliers = new HashSet<>();
        for (int i = 0; i < ateliers.length(); i++) uuidsAteliers.add(cle(ateliers.getJSONObject(i).optString("uuid", null)));
        return new Set[]{uuidsJournees, uuidsAteliers};
    }

    /** Vrai si l'erreur signifie « table inexistante en ligne » (et non une coupure réseau). */
    private static boolean tablePlanningAbsente(Exception e) {
        String m = e.getMessage() == null ? "" : e.getMessage().toLowerCase();
        return m.contains("code 404") || m.contains("pgrst205") || m.contains("42p01")
                || m.contains("does not exist") || m.contains("could not find the table");
    }

    /**
     * Envoie en ligne les suppressions de journées et d'ateliers faites sur cet ordinateur (ateliers d'abord),
     * puis les oublie. Supprimer en ligne un élément qui n'y est plus (ou n'y a jamais été) ne fait rien.
     */
    private void pousserSuppressionsPlanning(Connection conn, RapportSync rapport) throws Exception {
        List<String[]> suppressions = new ArrayList<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT uuid, type FROM planning_suppressions ORDER BY CASE WHEN type = 'ATELIER' THEN 0 ELSE 1 END")) {
            while (rs.next()) suppressions.add(new String[]{rs.getString(1), rs.getString(2)});
        }
        for (String[] s : suppressions) {
            String uuid = java.net.URLEncoder.encode(s[0].trim(), java.nio.charset.StandardCharsets.UTF_8);
            if ("ATELIER".equals(s[1])) {
                JSONArray lignes = client.recupererOu("ateliers", "id", "uuid=eq." + uuid);
                for (int i = 0; i < lignes.length(); i++) {
                    int id = lignes.getJSONObject(i).getInt("id");
                    client.supprimerOu("atelier_epreuves", "atelier_id=eq." + id);
                    client.supprimerOu("ateliers", "id=eq." + id);
                    rapport.planningSupprime++;
                }
            } else {
                JSONArray lignes = client.recupererOu("journees", "id", "uuid=eq." + uuid);
                for (int i = 0; i < lignes.length(); i++) {
                    int id = lignes.getJSONObject(i).getInt("id");
                    JSONArray enfants = client.recupererOu("ateliers", "id", "journee_id=eq." + id);
                    for (int k = 0; k < enfants.length(); k++) {
                        int atelierId = enfants.getJSONObject(k).getInt("id");
                        client.supprimerOu("atelier_epreuves", "atelier_id=eq." + atelierId);
                        client.supprimerOu("ateliers", "id=eq." + atelierId);
                    }
                    client.supprimerOu("journees", "id=eq." + id);
                    rapport.planningSupprime++;
                }
            }
            try (PreparedStatement del = conn.prepareStatement("DELETE FROM planning_suppressions WHERE uuid = ?")) {
                del.setString(1, s[0]);
                del.executeUpdate();
            }
        }
    }

    /**
     * Supprime ici les journées et ateliers qui étaient déjà en ligne (en_ligne) et n'y sont plus :
     * un autre appareil les a supprimés. Ceux créés ici et jamais envoyés sont gardés (ils vont partir).
     */
    private void supprimerPlanningSupprimeEnLigne(Connection conn, RapportSync rapport,
                                                  Set<String> uuidsJournees, Set<String> uuidsAteliers) throws SQLException {
        rapport.planningSupprime += supprimerLocalSiAbsent(conn,
                "SELECT id, uuid FROM ateliers WHERE en_ligne = TRUE", "DELETE FROM ateliers WHERE id = ?", uuidsAteliers);
        rapport.planningSupprime += supprimerLocalSiAbsent(conn,
                "SELECT id, uuid FROM journees WHERE en_ligne = TRUE", "DELETE FROM journees WHERE id = ?", uuidsJournees);
    }

    //  INSCRIPTIONS

    private void tirerInscriptions(Connection conn, RapportSync rapport) throws Exception {
        JSONArray distantes = client.recuperer("inscriptions_epreuve", "*,pilotes(numero_licence),epreuves(uuid)");
        for (int i = 0; i < distantes.length(); i++) {
            JSONObject r = distantes.getJSONObject(i);
            JSONObject piloteEmb = r.optJSONObject("pilotes");
            JSONObject epreuveEmb = r.optJSONObject("epreuves");
            if (piloteEmb == null || epreuveEmb == null) continue;

            Integer piloteId = trouverId(conn, "SELECT id FROM pilotes WHERE numero_licence = ?", piloteEmb.optString("numero_licence", null));
            Integer epreuveId = trouverId(conn, "SELECT id FROM epreuves WHERE uuid = ?", epreuveEmb.optString("uuid", null));
            if (piloteId == null || epreuveId == null) continue; // sera traité à la prochaine synchronisation

            Integer existant = trouverId(conn, "SELECT id FROM inscriptions_epreuve WHERE pilote_id = ? AND epreuve_id = ?", piloteId, epreuveId);
            if (existant == null) {
                try (PreparedStatement ins = conn.prepareStatement("INSERT INTO inscriptions_epreuve (pilote_id, epreuve_id) VALUES (?,?)")) {
                    ins.setInt(1, piloteId);
                    ins.setInt(2, epreuveId);
                    ins.executeUpdate();
                }
                rapport.inscriptionsRecues++;
            }
        }
    }

    private void pousserInscriptions(Connection conn, RapportSync rapport) throws Exception {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT p.supabase_id AS pilote_sid, e.supabase_id AS epreuve_sid " +
                             "FROM inscriptions_epreuve i " +
                             "JOIN pilotes p ON p.id = i.pilote_id " +
                             "JOIN epreuves e ON e.id = i.epreuve_id")) {
            while (rs.next()) {
                int piloteSid = rs.getInt("pilote_sid");
                boolean piloteSidNull = rs.wasNull();
                int epreuveSid = rs.getInt("epreuve_sid");
                boolean epreuveSidNull = rs.wasNull();
                if (piloteSidNull || epreuveSidNull) continue; // pas encore poussés : traité au prochain tour

                JSONObject payload = new JSONObject();
                payload.put("pilote_id", piloteSid);
                payload.put("epreuve_id", epreuveSid);
                client.envoyer("inscriptions_epreuve", payload, "pilote_id,epreuve_id");
                rapport.inscriptionsEnvoyees++;
            }
        }
    }

    //  RÉSULTATS

    private void tirerResultats(Connection conn, RapportSync rapport) throws Exception {
        JSONArray distantes = client.recuperer("resultats", "*,pilotes(numero_licence),epreuves(uuid)");
        for (int i = 0; i < distantes.length(); i++) {
            JSONObject r = distantes.getJSONObject(i);
            JSONObject piloteEmb = r.optJSONObject("pilotes");
            JSONObject epreuveEmb = r.optJSONObject("epreuves");
            if (piloteEmb == null || epreuveEmb == null) continue;

            Integer piloteId = trouverId(conn, "SELECT id FROM pilotes WHERE numero_licence = ?", piloteEmb.optString("numero_licence", null));
            Integer epreuveId = trouverId(conn, "SELECT id FROM epreuves WHERE uuid = ?", epreuveEmb.optString("uuid", null));
            if (piloteId == null || epreuveId == null) continue;

            Instant majDistante = lireInstant(r, "updated_at");
            String valeursJson = r.optString("valeurs_json", "{}");
            double points = r.optDouble("points", 0);
            boolean disqualifie = r.optBoolean("disqualifie", false);
            String saisiPar = r.optString("saisi_par", null);

            Integer existant = trouverId(conn, "SELECT id FROM resultats WHERE epreuve_id = ? AND pilote_id = ?", epreuveId, piloteId);
            if (existant != null) {
                Instant majLocale = lireInstantLocal(conn, "resultats", existant);
                if (estPlusRecent(majDistante, majLocale)) {
                    try (PreparedStatement maj = conn.prepareStatement(
                            "UPDATE resultats SET valeurs_json=?, points=?, disqualifie=?, saisi_par=?, updated_at=?, a_envoyer=FALSE WHERE id=?")) {
                        maj.setString(1, valeursJson);
                        maj.setDouble(2, points);
                        maj.setBoolean(3, disqualifie);
                        maj.setString(4, saisiPar);
                        maj.setTimestamp(5, Timestamp.from(majDistante != null ? majDistante : Instant.now()));
                        maj.setInt(6, existant);
                        maj.executeUpdate();
                    }
                    rapport.resultatsRecus++;
                }
            } else {
                try (PreparedStatement ins = conn.prepareStatement(
                        "INSERT INTO resultats (epreuve_id, pilote_id, valeurs_json, points, disqualifie, saisi_par, updated_at, a_envoyer) VALUES (?,?,?,?,?,?,?,FALSE)")) {
                    ins.setInt(1, epreuveId);
                    ins.setInt(2, piloteId);
                    ins.setString(3, valeursJson);
                    ins.setDouble(4, points);
                    ins.setBoolean(5, disqualifie);
                    ins.setString(6, saisiPar);
                    ins.setTimestamp(7, Timestamp.from(majDistante != null ? majDistante : Instant.now()));
                    ins.executeUpdate();
                }
                rapport.resultatsRecus++;
            }
        }
    }

    /** seulementAEnvoyer : vrai pour n'envoyer que les scores pas encore envoyés */
    private void pousserResultats(Connection conn, RapportSync rapport, boolean seulementAEnvoyer) throws Exception {
        List<Integer> envoyes = new ArrayList<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT r.id, r.valeurs_json, r.points, r.disqualifie, r.saisi_par, r.updated_at, " +
                             "p.supabase_id AS pilote_sid, e.supabase_id AS epreuve_sid " +
                             "FROM resultats r " +
                             "JOIN pilotes p ON p.id = r.pilote_id " +
                             "JOIN epreuves e ON e.id = r.epreuve_id" +
                             (seulementAEnvoyer ? " WHERE r.a_envoyer = TRUE" : ""))) {
            while (rs.next()) {
                int piloteSid = rs.getInt("pilote_sid");
                boolean piloteSidNull = rs.wasNull();
                int epreuveSid = rs.getInt("epreuve_sid");
                boolean epreuveSidNull = rs.wasNull();
                if (piloteSidNull || epreuveSidNull) continue;

                JSONObject payload = new JSONObject();
                payload.put("pilote_id", piloteSid);
                payload.put("epreuve_id", epreuveSid);
                payload.put("valeurs_json", rs.getString("valeurs_json"));
                payload.put("points", rs.getDouble("points"));
                payload.put("disqualifie", rs.getBoolean("disqualifie"));
                mettreOuNull(payload, "saisi_par", rs.getString("saisi_par"));
                payload.put("updated_at", versIso(rs.getTimestamp("updated_at")));

                client.envoyer("resultats", payload, "epreuve_id,pilote_id");
                rapport.resultatsEnvoyes++;
                envoyes.add(rs.getInt("id"));
            }
        }
        // Ces résultats sont maintenant en ligne (validé avec le reste de la transaction)
        try (PreparedStatement ps = conn.prepareStatement("UPDATE resultats SET a_envoyer = FALSE WHERE id = ?")) {
            for (int id : envoyes) {
                ps.setInt(1, id);
                ps.executeUpdate();
            }
        }
    }

    //  HISTORIQUE DES POINTS

    private static final String MESSAGE_HISTORIQUE_ABSENT = "L'historique des points n'a pas été synchronisé : "
            + "la table historique_points n'existe pas encore en ligne. Créez-la avec Base-de-donnees/schema.sql "
            + "(éditeur SQL de Supabase), puis recommencez.";

    /** Vrai si l'erreur signifie "table inexistante" */
    private static boolean tableAbsente(Exception e) {
        String m = e.getMessage() == null ? "" : e.getMessage().toLowerCase();
        return m.contains("code 404") || m.contains("pgrst205") || m.contains("42p01")
                || m.contains("does not exist") || m.contains("could not find the table");
    }

    private void tirerHistoriqueSecurise(Connection conn, RapportSync rapport) throws Exception {
        try {
            tirerHistorique(conn, rapport);
        } catch (Exception e) {
            if (!tableAbsente(e)) throw e;
            rapport.ajouterAvertissement(MESSAGE_HISTORIQUE_ABSENT);
        }
    }

    private void pousserHistoriqueSecurise(Connection conn, RapportSync rapport) throws Exception {
        try {
            pousserHistorique(conn, rapport);
        } catch (Exception e) {
            if (!tableAbsente(e)) throw e;
            rapport.ajouterAvertissement(MESSAGE_HISTORIQUE_ABSENT);
        }
    }

    /** Ajoute les lignes en ligne absentes en local */
    private void tirerHistorique(Connection conn, RapportSync rapport) throws Exception {
        JSONArray distantes = client.recuperer("historique_points", "*");
        Set<String> connus = lireClesLocales(conn, "SELECT uuid FROM historique_points");
        String sql = "INSERT INTO historique_points (uuid, date_action, auteur, auteur_role, pilote_licence, pilote_nom, "
                + "epreuve_uuid, epreuve_nom, categorie, type_action, points_avant, points_apres, motif, valeurs_json, a_envoyer) "
                + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,FALSE)";
        try (PreparedStatement ins = conn.prepareStatement(sql)) {
            for (int i = 0; i < distantes.length(); i++) {
                JSONObject r = distantes.getJSONObject(i);
                String uuid = texte(r, "uuid");
                if (uuid == null || uuid.isBlank() || !connus.add(cle(uuid))) continue;
                Instant date = lireInstant(r, "date_action");
                ins.setString(1, uuid);
                ins.setTimestamp(2, Timestamp.from(date != null ? date : Instant.now()));
                ins.setString(3, texte(r, "auteur"));
                ins.setString(4, texte(r, "auteur_role"));
                ins.setString(5, texte(r, "pilote_licence"));
                ins.setString(6, texte(r, "pilote_nom"));
                ins.setString(7, texte(r, "epreuve_uuid"));
                ins.setString(8, texte(r, "epreuve_nom"));
                ins.setString(9, texte(r, "categorie"));
                String type = texte(r, "type_action");
                ins.setString(10, type != null ? type : "MODIFICATION");
                setNullableDouble(ins, 11, r, "points_avant");
                setNullableDouble(ins, 12, r, "points_apres");
                ins.setString(13, texte(r, "motif"));
                ins.setString(14, texte(r, "valeurs_json"));
                ins.executeUpdate();
                rapport.historiqueRecu++;
            }
        }
    }

    /** Envoie les lignes écrites ici ; une ligne déjà en ligne (même uuid) est ignorée par Supabase. */
    private void pousserHistorique(Connection conn, RapportSync rapport) throws Exception {
        List<Integer> ids = new ArrayList<>();
        JSONArray lignes = new JSONArray();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT * FROM historique_points WHERE a_envoyer = TRUE ORDER BY date_action, id")) {
            while (rs.next()) {
                JSONObject o = new JSONObject();
                o.put("uuid", rs.getString("uuid"));
                o.put("date_action", versIso(rs.getTimestamp("date_action")));
                mettreOuNull(o, "auteur", rs.getString("auteur"));
                mettreOuNull(o, "auteur_role", rs.getString("auteur_role"));
                mettreOuNull(o, "pilote_licence", rs.getString("pilote_licence"));
                mettreOuNull(o, "pilote_nom", rs.getString("pilote_nom"));
                mettreOuNull(o, "epreuve_uuid", rs.getString("epreuve_uuid"));
                mettreOuNull(o, "epreuve_nom", rs.getString("epreuve_nom"));
                mettreOuNull(o, "categorie", rs.getString("categorie"));
                o.put("type_action", rs.getString("type_action"));
                mettreDoubleOuNull(o, "points_avant", rs, "points_avant");
                mettreDoubleOuNull(o, "points_apres", rs, "points_apres");
                mettreOuNull(o, "motif", rs.getString("motif"));
                mettreOuNull(o, "valeurs_json", rs.getString("valeurs_json"));
                lignes.put(o);
                ids.add(rs.getInt("id"));
            }
        }
        // Envoi par paquets de 200 lignes
        for (int debut = 0; debut < lignes.length(); debut += 200) {
            JSONArray paquet = new JSONArray();
            for (int i = debut; i < Math.min(debut + 200, lignes.length()); i++) paquet.put(lignes.get(i));
            client.insererSansDoublon("historique_points", paquet, "uuid");
        }
        // Lignes maintenant en ligne (validé avec le reste de la transaction)
        try (PreparedStatement ps = conn.prepareStatement("UPDATE historique_points SET a_envoyer = FALSE WHERE id = ?")) {
            for (int id : ids) {
                ps.setInt(1, id);
                ps.executeUpdate();
            }
        }
        rapport.historiqueEnvoye += ids.size();
    }

    /** Texte JSON ou null si absent ou null */
    private static String texte(JSONObject o, String champ) {
        return !o.has(champ) || o.isNull(champ) ? null : o.optString(champ, null);
    }

    /**
     * Mémorise l'id Supabase des pilotes et épreuves déjà en ligne
     */
    private void completerIdsSupabase(Connection conn) throws Exception {
        JSONArray pilotes = client.recuperer("pilotes", "id,numero_licence");
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE pilotes SET supabase_id = ? WHERE LOWER(TRIM(numero_licence)) = ? "
                        + "AND (supabase_id IS NULL OR supabase_id <> ?)")) {
            for (int i = 0; i < pilotes.length(); i++) {
                JSONObject r = pilotes.getJSONObject(i);
                String licence = texte(r, "numero_licence");
                if (licence == null) continue;
                ps.setInt(1, r.getInt("id"));
                ps.setString(2, cle(licence));
                ps.setInt(3, r.getInt("id"));
                ps.executeUpdate();
            }
        }
        JSONArray epreuves = client.recuperer("epreuves", "id,uuid");
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE epreuves SET supabase_id = ? WHERE LOWER(TRIM(uuid)) = ? "
                        + "AND (supabase_id IS NULL OR supabase_id <> ?)")) {
            for (int i = 0; i < epreuves.length(); i++) {
                JSONObject r = epreuves.getJSONObject(i);
                String uuid = texte(r, "uuid");
                if (uuid == null) continue;
                ps.setInt(1, r.getInt("id"));
                ps.setString(2, cle(uuid));
                ps.setInt(3, r.getInt("id"));
                ps.executeUpdate();
            }
        }
    }

    // ============================================================ Utilitaires internes

    private Integer trouverId(Connection conn, String sql, Object... params) throws SQLException {
        if (params.length > 0 && params[0] == null) return null; // évite de chercher sur une valeur inconnue
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : null;
            }
        }
    }

    private Instant lireInstantLocal(Connection conn, String table, int id) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement("SELECT updated_at FROM " + table + " WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Timestamp ts = rs.getTimestamp(1);
                    return ts != null ? ts.toInstant() : null;
                }
            }
        }
        return null;
    }

    private Instant lireInstant(JSONObject o, String champ) {
        String s = o.optString(champ, null);
        if (s == null || s.isBlank()) return null;
        try {
            return OffsetDateTime.parse(s).toInstant();
        } catch (Exception e) {
            try {
                return Instant.parse(s);
            } catch (Exception e2) {
                return null;
            }
        }
    }

    private boolean estPlusRecent(Instant distante, Instant locale) {
        if (ecraser) return true;
        if (distante == null) return false;
        return locale == null || distante.isAfter(locale);
    }

    private String versIso(Timestamp ts) {
        return (ts != null ? ts.toInstant() : Instant.now()).toString();
    }

    private void setNullableDouble(PreparedStatement ps, int index, JSONObject o, String champ) throws SQLException {
        if (!o.has(champ) || o.isNull(champ)) ps.setNull(index, Types.DOUBLE);
        else ps.setDouble(index, o.getDouble(champ));
    }

    private void setNullableInt(PreparedStatement ps, int index, JSONObject o, String champ) throws SQLException {
        if (!o.has(champ) || o.isNull(champ)) ps.setNull(index, Types.INTEGER);
        else ps.setInt(index, o.getInt(champ));
    }

    private void mettreOuNull(JSONObject o, String champ, String valeur) {
        o.put(champ, valeur == null ? JSONObject.NULL : valeur);
    }

    private void mettreDoubleOuNull(JSONObject o, String champ, ResultSet rs, String colonne) throws SQLException {
        double v = rs.getDouble(colonne);
        o.put(champ, rs.wasNull() ? JSONObject.NULL : v);
    }

    private void mettreIntOuNull(JSONObject o, String champ, ResultSet rs, String colonne) throws SQLException {
        int v = rs.getInt(colonne);
        o.put(champ, rs.wasNull() ? JSONObject.NULL : v);
    }
}
